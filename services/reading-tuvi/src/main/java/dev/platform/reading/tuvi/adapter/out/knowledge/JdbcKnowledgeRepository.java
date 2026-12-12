package dev.platform.reading.tuvi.adapter.out.knowledge;

import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The same doctrine corpus is used for both Vietnamese and Chinese chart schools. Texts come from
 * the reading-core in-memory snapshot (one load per knowledge version, not one query per text).
 */
public class JdbcKnowledgeRepository implements KnowledgePort {

  static final String SCHOOL = "iztro-default";

  private final dev.platform.reading.core.adapter.out.knowledge.JdbcKnowledgeRepository delegate;

  public JdbcKnowledgeRepository(JdbcTemplate jdbc, boolean serveDrafts) {
    this(
        jdbc,
        serveDrafts,
        dev.platform.reading.core.adapter.out.knowledge.JdbcKnowledgeRepository.DEFAULT_REFRESH);
  }

  public JdbcKnowledgeRepository(JdbcTemplate jdbc, boolean serveDrafts, Duration refresh) {
    delegate =
        new dev.platform.reading.core.adapter.out.knowledge.JdbcKnowledgeRepository(
            jdbc, SCHOOL, serveDrafts, refresh, Clock.systemUTC());
  }

  @Override
  public Optional<String> find(KnowledgeKey key, String lang) {
    return delegate.find(key.value(), lang);
  }

  @Override
  public long version() {
    return delegate.version();
  }

  /** Drops the snapshot; wired to the importer's change listener. */
  public void invalidate() {
    delegate.invalidate();
  }
}
