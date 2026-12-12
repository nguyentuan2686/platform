package dev.platform.reading.core.adapter.out.knowledge;

import dev.platform.reading.core.adapter.out.knowledge.KnowledgeSource.Lookup;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Serves knowledge texts of one school from an in-memory snapshot, so a reading costs one load
 * instead of one query per text. The table only changes through {@link JsonlKnowledgeImporter},
 * which bumps {@code knowledge_meta.version}: the snapshot is reloaded when a version check (at
 * most once per {@code refresh} interval, or whenever a caller reads {@link #version()}) sees a new
 * version, and at once after {@link #invalidate()}. The snapshot loads lazily, so the first lookup
 * after the startup import sees the imported rows. If a load fails, lookups fall back to one query
 * per key until the next retry, one interval later.
 */
public class JdbcKnowledgeRepository {

  public static final Duration DEFAULT_REFRESH = Duration.ofSeconds(30);

  private static final Logger LOG = LoggerFactory.getLogger(JdbcKnowledgeRepository.class);

  private record Snapshot(long version, Map<Lookup, String> texts, Instant checkedAt) {}

  private final KnowledgeSource source;
  private final Duration refresh;
  private final Clock clock;
  private final AtomicReference<Snapshot> snapshot = new AtomicReference<>();
  private final AtomicLong generation = new AtomicLong();
  private final Object reloadLock = new Object();
  private volatile Instant loadFailedAt;

  /**
   * {@code serveDrafts} ({@code KNOWLEDGE_SERVE_DRAFTS}, default false): also serve {@code draft}
   * records, so the owner can read new texts in the local preview before approving them. Never set
   * in a k8s overlay.
   */
  public JdbcKnowledgeRepository(JdbcTemplate jdbc, String school, boolean serveDrafts) {
    this(jdbc, school, serveDrafts, DEFAULT_REFRESH, Clock.systemUTC());
  }

  public JdbcKnowledgeRepository(
      JdbcTemplate jdbc, String school, boolean serveDrafts, Duration refresh, Clock clock) {
    this(new JdbcKnowledgeSource(jdbc, school, serveDrafts), refresh, clock);
  }

  JdbcKnowledgeRepository(KnowledgeSource source, Duration refresh, Clock clock) {
    if (refresh.isNegative()) {
      throw new IllegalArgumentException("knowledge refresh interval must not be negative");
    }
    this.source = source;
    this.refresh = refresh;
    this.clock = clock;
  }

  public Optional<String> find(String key, String lang) {
    Snapshot s = current();
    if (s == null) {
      return source.find(key, lang);
    }
    return Optional.ofNullable(s.texts().get(new Lookup(key, lang)));
  }

  /**
   * The live version (one query). A version other than the snapshot's drops the snapshot, so texts
   * looked up next belong to the version the caller just read (e.g. for a cache key).
   */
  public long version() {
    long v = source.version();
    Snapshot s = snapshot.get();
    if (s != null && s.version() != v) {
      invalidate();
    }
    return v;
  }

  /** Drops the snapshot; the next lookup reloads it. Called after an import changed the table. */
  public void invalidate() {
    generation.incrementAndGet();
    snapshot.set(null);
    loadFailedAt = null;
  }

  private boolean fresh(Snapshot s, Instant now) {
    return s != null && now.isBefore(s.checkedAt().plus(refresh));
  }

  private Snapshot current() {
    Snapshot s = snapshot.get();
    if (fresh(s, clock.instant())) {
      return s;
    }
    synchronized (reloadLock) {
      s = snapshot.get();
      Instant now = clock.instant();
      if (fresh(s, now)) {
        return s;
      }
      Instant failed = loadFailedAt;
      if (s == null && failed != null && now.isBefore(failed.plus(refresh))) {
        return null;
      }
      long gen = generation.get();
      Snapshot next;
      try {
        long v = source.version();
        if (s != null && s.version() == v) {
          next = new Snapshot(v, s.texts(), now);
        } else {
          next = new Snapshot(v, Map.copyOf(source.loadAll()), now);
          LOG.info("knowledge snapshot loaded: version={} records={}", v, next.texts().size());
        }
      } catch (RuntimeException e) {
        LOG.warn(
            "knowledge snapshot load failed, serving per-key queries: {}",
            e.getClass().getSimpleName());
        snapshot.set(null);
        loadFailedAt = now;
        return null;
      }
      // An invalidate() during the load may mean the rows read are already outdated: use them for
      // this lookup only and leave the next lookup to reload.
      if (generation.get() == gen) {
        snapshot.set(next);
        loadFailedAt = null;
      }
      return next;
    }
  }
}
