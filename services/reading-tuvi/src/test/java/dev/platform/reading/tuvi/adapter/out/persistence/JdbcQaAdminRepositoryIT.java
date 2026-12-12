package dev.platform.reading.tuvi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.adapter.out.persistence.JdbcQaAdminRepository;
import dev.platform.reading.core.application.qa.admin.AdminCriteria;
import dev.platform.reading.core.application.qa.admin.AdminKind;
import dev.platform.reading.core.application.qa.admin.AdminRow;
import dev.platform.reading.core.application.qa.admin.AdminSource;
import dev.platform.reading.core.application.qa.admin.AdminTurnRow;
import dev.platform.reading.core.application.qa.admin.AdminWindowRow;
import dev.platform.reading.core.application.qa.admin.Rating;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The admin read side and qa_review against real Postgres and the migrations up to V9. */
class JdbcQaAdminRepositoryIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final Instant NOW = Instant.parse("2026-12-10T03:00:00Z");
  static final Instant FROM = NOW.minusSeconds(86_400);
  static final Instant TO = NOW.plusSeconds(60);
  static JdbcTemplate jdbc;

  JdbcQaAdminRepository repo;

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
    jdbc = new JdbcTemplate(ds);
  }

  @BeforeEach
  void clean() {
    jdbc.update("delete from qa_reading");
    repo = new JdbcQaAdminRepository(jdbc);
  }

  /** A reading with its first message; answered when {@code provider} is set. */
  UUID reading(
      Instant at,
      String kind,
      String topic,
      String status,
      String source,
      String refusal,
      String credit,
      String provider) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into qa_reading (id, subject_kind, subject_id, kind, topic, lang, chart_hash,"
            + " status, refusal_reason, credit_source, answer_source, prompt_version, created_at)"
            + " values (?, 'account', ?, ?, ?, 'vi', 'h', ?, ?, ?, ?, 10, ?)",
        id,
        UUID.randomUUID(),
        kind,
        topic,
        status,
        refusal,
        credit,
        source,
        Timestamp.from(at));
    message(id, 0, at, provider, provider == null ? null : at.plusSeconds(2));
    return id;
  }

  void message(UUID id, int seq, Instant at, String provider, Instant answeredAt) {
    jdbc.update(
        "insert into qa_message (reading_id, seq, client_message_id, question_enc, answer_enc,"
            + " provider, created_at, answered_at) values (?, ?, ?, ?, ?, ?, ?, ?)",
        id,
        seq,
        UUID.randomUUID(),
        new byte[] {(byte) seq},
        answeredAt == null ? null : new byte[] {9},
        provider,
        Timestamp.from(at),
        answeredAt == null ? null : Timestamp.from(answeredAt));
  }

  static AdminCriteria all() {
    return new AdminCriteria(FROM, TO, null, null, null);
  }

  @Test
  void find_lists_the_window_newest_first_with_kind_source_turns_and_review() {
    UUID llm =
        reading(NOW.minusSeconds(30), "PAID", "TaiLoc", "ANSWERED", "llm", null, "CREDIT", "groq");
    message(llm, 1, NOW.minusSeconds(20), "gemini", NOW.minusSeconds(19));
    UUID admin =
        reading(
            NOW.minusSeconds(20),
            "PAID",
            "SucKhoe",
            "ANSWERED",
            "extractive",
            null,
            "ADMIN",
            "extractive");
    UUID refused =
        reading(NOW.minusSeconds(10), "FREE", "TaiLoc", "REFUSED", null, "OFF_TOPIC", null, null);
    UUID pending = reading(NOW, "FREE", "TaiLoc", "PENDING", null, null, null, null);
    reading(NOW.minusSeconds(2 * 86_400), "FREE", "TaiLoc", "ANSWERED", "llm", null, null, "groq");
    assertThat(repo.saveReview(llm, Rating.BAD, "sai sao", NOW)).isTrue();

    List<AdminRow> rows = repo.find(all(), 0, 10);

    assertThat(rows).extracting(AdminRow::readingId).containsExactly(pending, refused, admin, llm);
    assertThat(rows)
        .extracting(AdminRow::source)
        .containsExactly(
            AdminSource.PENDING, AdminSource.REFUSED, AdminSource.EXTRACTIVE, AdminSource.LLM);
    assertThat(rows)
        .extracting(AdminRow::kind)
        .containsExactly(AdminKind.FREE, AdminKind.FREE, AdminKind.ADMIN, AdminKind.PAID);
    AdminRow first = rows.get(3);
    assertThat(first.turns()).isEqualTo(2);
    assertThat(first.provider()).isEqualTo("groq");
    assertThat(first.promptVersion()).isEqualTo(10);
    assertThat(first.firstQuestionEnc()).containsExactly(0);
    assertThat(first.review().rating()).isEqualTo(Rating.BAD);
    assertThat(first.review().note()).isEqualTo("sai sao");
    assertThat(repo.count(all())).isEqualTo(4);
    assertThat(repo.find(all(), 1, 2))
        .extracting(AdminRow::readingId)
        .containsExactly(refused, admin);
  }

  @Test
  void filters_by_topic_source_and_kind() {
    UUID paid =
        reading(NOW.minusSeconds(30), "PAID", "TaiLoc", "ANSWERED", "llm", null, "CREDIT", "groq");
    UUID admin =
        reading(NOW.minusSeconds(20), "PAID", "SucKhoe", "ANSWERED", "llm", null, "ADMIN", "groq");
    UUID failed = reading(NOW.minusSeconds(10), "FREE", "TaiLoc", "FAILED", null, null, null, null);
    UUID refundedRefusal =
        reading(NOW, "PAID", "TaiLoc", "REFUNDED", null, "OFF_TOPIC", "CREDIT", null);

    assertThat(ids(new AdminCriteria(FROM, TO, "SucKhoe", null, null))).containsExactly(admin);
    assertThat(ids(new AdminCriteria(FROM, TO, null, AdminSource.FAILED, null)))
        .containsExactly(failed);
    assertThat(ids(new AdminCriteria(FROM, TO, null, AdminSource.REFUSED, null)))
        .containsExactly(refundedRefusal);
    assertThat(ids(new AdminCriteria(FROM, TO, null, null, AdminKind.ADMIN)))
        .containsExactly(admin);
    assertThat(ids(new AdminCriteria(FROM, TO, null, null, AdminKind.PAID)))
        .containsExactly(refundedRefusal, paid);
    assertThat(ids(new AdminCriteria(FROM, TO, null, null, AdminKind.FREE)))
        .containsExactly(failed);
    assertThat(repo.count(new AdminCriteria(FROM, TO, null, AdminSource.LLM, AdminKind.PAID)))
        .isEqualTo(1);
  }

  List<UUID> ids(AdminCriteria c) {
    return repo.find(c, 0, 50).stream().map(AdminRow::readingId).toList();
  }

  @Test
  void turns_and_find_one_read_every_message_of_the_given_readings() {
    UUID a = reading(NOW, "PAID", "TaiLoc", "ANSWERED", "llm", null, "CREDIT", "groq");
    message(a, 1, NOW.plusSeconds(5), null, null);
    UUID b = reading(NOW, "FREE", "TaiLoc", "ANSWERED", "llm", null, null, "groq");
    reading(NOW, "FREE", "TaiLoc", "ANSWERED", "llm", null, null, "groq");

    List<AdminTurnRow> turns = repo.turns(List.of(a, b));

    assertThat(turns).hasSize(3);
    assertThat(turns.stream().filter(t -> t.readingId().equals(a)))
        .extracting(AdminTurnRow::seq)
        .containsExactly(0, 1);
    assertThat(repo.turns(List.of())).isEmpty();
    assertThat(repo.findOne(a)).get().extracting(AdminRow::turns).isEqualTo(2);
    assertThat(repo.findOne(UUID.randomUUID())).isEmpty();
  }

  @Test
  void save_review_upserts_and_refuses_an_unknown_reading() {
    UUID id = reading(NOW, "PAID", "TaiLoc", "ANSWERED", "llm", null, "CREDIT", "groq");

    assertThat(repo.saveReview(id, Rating.GOOD, null, NOW)).isTrue();
    assertThat(repo.saveReview(id, Rating.BAD, "kém", NOW.plusSeconds(1))).isTrue();
    assertThat(repo.saveReview(UUID.randomUUID(), Rating.GOOD, null, NOW)).isFalse();

    var review = repo.findOne(id).orElseThrow().review();
    assertThat(review.rating()).isEqualTo(Rating.BAD);
    assertThat(review.note()).isEqualTo("kém");
    assertThat(review.reviewedAt()).isEqualTo(NOW.plusSeconds(1));
    assertThat(jdbc.queryForObject("select count(*) from qa_review", Integer.class)).isEqualTo(1);
  }

  @Test
  void window_counts_by_source_and_times_model_answers_only() {
    UUID a =
        reading(NOW.minusSeconds(100), "PAID", "TaiLoc", "ANSWERED", "llm", null, "CREDIT", "groq");
    message(a, 1, NOW.minusSeconds(50), "gemini", NOW.minusSeconds(40)); // 10 s
    reading(NOW.minusSeconds(90), "FREE", "TaiLoc", "ANSWERED", "llm", null, null, "groq"); // 2 s
    reading(
        NOW.minusSeconds(80), "FREE", "TaiLoc", "ANSWERED", "extractive", null, null, "extractive");
    reading(NOW.minusSeconds(70), "FREE", "TaiLoc", "REFUSED", null, "OFF_TOPIC", null, null);
    reading(
        NOW.minusSeconds(3 * 86_400), "FREE", "TaiLoc", "REFUSED", null, "OFF_TOPIC", null, null);

    AdminWindowRow w = repo.window(FROM, TO);

    assertThat(w.bySource())
        .containsEntry(AdminSource.LLM, 2)
        .containsEntry(AdminSource.EXTRACTIVE, 1)
        .containsEntry(AdminSource.REFUSED, 1)
        .doesNotContainKey(AdminSource.FAILED);
    assertThat(w.avgLatencyMs()).isEqualTo(4667L);
    assertThat(w.p95LatencyMs()).isBetween(9000L, 10_000L);

    AdminWindowRow empty = repo.window(NOW.plusSeconds(3600), NOW.plusSeconds(7200));
    assertThat(empty.bySource()).isEmpty();
    assertThat(empty.avgLatencyMs()).isNull();
    assertThat(empty.p95LatencyMs()).isNull();
  }
}
