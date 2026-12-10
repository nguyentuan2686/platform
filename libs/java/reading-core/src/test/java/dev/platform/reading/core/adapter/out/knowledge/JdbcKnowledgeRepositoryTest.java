package dev.platform.reading.core.adapter.out.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.adapter.out.knowledge.KnowledgeSource.Lookup;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class JdbcKnowledgeRepositoryTest {

  static final Duration REFRESH = Duration.ofSeconds(30);

  /** One field per SQL statement the repository can run, so a test can count them. */
  static final class FakeSource implements KnowledgeSource {
    final boolean serveDrafts;
    final Map<Lookup, String> approved = new HashMap<>();
    final Map<Lookup, String> drafts = new HashMap<>();
    long version = 1;
    int versionCalls;
    int loadCalls;
    int findCalls;
    boolean failLoad;

    FakeSource(boolean serveDrafts) {
      this.serveDrafts = serveDrafts;
    }

    @Override
    public long version() {
      versionCalls++;
      return version;
    }

    @Override
    public Map<Lookup, String> loadAll() {
      loadCalls++;
      if (failLoad) {
        throw new IllegalStateException("load failed");
      }
      Map<Lookup, String> all = new HashMap<>(approved);
      if (serveDrafts) {
        all.putAll(drafts);
      }
      return all;
    }

    @Override
    public Optional<String> find(String key, String lang) {
      findCalls++;
      Lookup l = new Lookup(key, lang);
      String v = approved.get(l);
      if (v == null && serveDrafts) {
        v = drafts.get(l);
      }
      return Optional.ofNullable(v);
    }

    int statements() {
      return versionCalls + loadCalls + findCalls;
    }
  }

  static final class MutableClock extends Clock {
    Instant now = Instant.parse("2026-12-10T00:00:00Z");

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }

    void advance(Duration d) {
      now = now.plus(d);
    }
  }

  final MutableClock clock = new MutableClock();

  JdbcKnowledgeRepository repo(FakeSource source) {
    return new JdbcKnowledgeRepository(source, REFRESH, clock);
  }

  @Test
  void many_lookups_cost_one_load_not_one_query_each() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "A");
    source.approved.put(new Lookup("b", "vi"), "B");
    JdbcKnowledgeRepository repo = repo(source);

    for (int i = 0; i < 50; i++) {
      assertThat(repo.find("a", "vi")).contains("A");
      assertThat(repo.find("b", "vi")).contains("B");
      assertThat(repo.find("missing", "vi")).isEmpty();
    }

    assertThat(source.loadCalls).isEqualTo(1);
    assertThat(source.findCalls).isZero();
    assertThat(source.statements()).isEqualTo(2); // one version check + one load
  }

  @Test
  void lookups_are_keyed_by_language_too() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "A-vi");
    source.approved.put(new Lookup("a", "en"), "A-en");
    JdbcKnowledgeRepository repo = repo(source);

    assertThat(repo.find("a", "vi")).contains("A-vi");
    assertThat(repo.find("a", "en")).contains("A-en");
    assertThat(repo.find("a", "zh")).isEmpty();
    assertThat(repo.find("a", null)).isEmpty();
  }

  @Test
  void the_version_is_checked_at_most_once_per_refresh_interval() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "A");
    JdbcKnowledgeRepository repo = repo(source);

    repo.find("a", "vi");
    clock.advance(REFRESH.minusSeconds(1));
    repo.find("a", "vi");
    assertThat(source.versionCalls).isEqualTo(1);

    clock.advance(Duration.ofSeconds(1));
    repo.find("a", "vi");
    assertThat(source.versionCalls).isEqualTo(2);
    assertThat(source.loadCalls).as("same version, no reload").isEqualTo(1);
  }

  @Test
  void a_version_bump_reloads_after_the_interval() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "old");
    JdbcKnowledgeRepository repo = repo(source);
    assertThat(repo.find("a", "vi")).contains("old");

    source.approved.put(new Lookup("a", "vi"), "new");
    source.version = 2;
    assertThat(repo.find("a", "vi")).as("within the interval").contains("old");

    clock.advance(REFRESH);
    assertThat(repo.find("a", "vi")).contains("new");
    assertThat(source.loadCalls).isEqualTo(2);
  }

  @Test
  void reading_a_new_version_reloads_on_the_next_lookup() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "old");
    JdbcKnowledgeRepository repo = repo(source);
    assertThat(repo.find("a", "vi")).contains("old");

    source.approved.put(new Lookup("a", "vi"), "new");
    source.version = 2;
    assertThat(repo.version()).isEqualTo(2);

    assertThat(repo.find("a", "vi"))
        .as("texts match the version a caller just read")
        .contains("new");
  }

  @Test
  void the_same_version_read_by_a_caller_keeps_the_snapshot() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "A");
    JdbcKnowledgeRepository repo = repo(source);
    repo.find("a", "vi");

    assertThat(repo.version()).isEqualTo(1);
    repo.find("a", "vi");

    assertThat(source.loadCalls).isEqualTo(1);
  }

  @Test
  void invalidate_reloads_on_the_next_lookup_even_without_a_version_change() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "old");
    JdbcKnowledgeRepository repo = repo(source);
    repo.find("a", "vi");

    source.approved.put(new Lookup("a", "vi"), "new");
    repo.invalidate();

    assertThat(repo.find("a", "vi")).contains("new");
  }

  @Test
  void drafts_are_served_only_when_serve_drafts_is_on() {
    for (boolean serveDrafts : new boolean[] {false, true}) {
      FakeSource source = new FakeSource(serveDrafts);
      source.approved.put(new Lookup("ok", "vi"), "approved");
      source.drafts.put(new Lookup("draft", "vi"), "draft");
      JdbcKnowledgeRepository repo = repo(source);

      assertThat(repo.find("ok", "vi")).contains("approved");
      assertThat(repo.find("draft", "vi").isPresent()).isEqualTo(serveDrafts);
    }
  }

  @Test
  void a_failed_load_falls_back_to_per_key_queries_and_retries_after_the_interval() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "A");
    source.failLoad = true;
    JdbcKnowledgeRepository repo = repo(source);

    assertThat(repo.find("a", "vi")).contains("A");
    assertThat(repo.find("missing", "vi")).isEmpty();
    assertThat(source.findCalls).isEqualTo(2);
    assertThat(source.loadCalls).as("no retry storm within the interval").isEqualTo(1);

    source.failLoad = false;
    clock.advance(REFRESH);
    assertThat(repo.find("a", "vi")).contains("A");
    assertThat(source.loadCalls).isEqualTo(2);
    assertThat(source.findCalls).isEqualTo(2);
  }

  @Test
  void a_zero_interval_checks_the_version_on_every_lookup() {
    FakeSource source = new FakeSource(false);
    source.approved.put(new Lookup("a", "vi"), "A");
    JdbcKnowledgeRepository repo = new JdbcKnowledgeRepository(source, Duration.ZERO, clock);

    repo.find("a", "vi");
    repo.find("a", "vi");

    assertThat(source.versionCalls).isEqualTo(2);
    assertThat(source.loadCalls).isEqualTo(1);
  }
}
