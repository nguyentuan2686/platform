package dev.platform.reading.tuvi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.adapter.out.persistence.JdbcQaAdminRepository;
import dev.platform.reading.core.adapter.out.persistence.JdbcQaDashboardRepository;
import dev.platform.reading.core.application.qa.admin.AdminCriteria;
import dev.platform.reading.core.application.qa.admin.AdminRow;
import dev.platform.reading.core.application.qa.admin.QaDashboard.ProviderUsage;
import dev.platform.reading.core.application.qa.admin.QaDashboard.RecentReading;
import dev.platform.reading.core.application.qa.admin.QaDashboard.TopicCount;
import dev.platform.reading.core.application.qa.admin.QaDashboardPort.LlmMetric;
import dev.platform.reading.core.application.qa.admin.QaDashboardPort.Metric;
import dev.platform.reading.tuvi.application.usage.Feature;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.VnDays;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The dashboard aggregates and the feature counters against real Postgres and the migrations. */
class JdbcAdminDashboardIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);
  // 2026-12-10 23:59 VN and 2026-12-11 00:01 VN
  static final Instant LATE = Instant.parse("2026-12-10T16:59:00Z");
  static final Instant EARLY = Instant.parse("2026-12-10T17:01:00Z");
  static final Instant SINCE = VnDays.historyStart(TODAY);

  static JdbcTemplate jdbc;
  JdbcQaDashboardRepository dashboard;
  JdbcFeatureUse features;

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
    jdbc.update("delete from llm_usage");
    jdbc.update("delete from llm_provider_state");
    jdbc.update("delete from feature_use_day");
    dashboard = new JdbcQaDashboardRepository(jdbc);
    features = new JdbcFeatureUse(jdbc);
  }

  UUID reading(Instant at, String kind, String topic, String status, String credit) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into qa_reading (id, subject_kind, subject_id, kind, topic, lang, chart_hash,"
            + " status, credit_source, created_at) values (?, 'account', ?, ?, ?, 'vi', 'h', ?, ?,"
            + " ?)",
        id,
        UUID.randomUUID(),
        kind,
        topic,
        status,
        credit,
        Timestamp.from(at));
    return id;
  }

  void message(UUID id, int seq, Instant at, String provider, Instant answeredAt) {
    jdbc.update(
        "insert into qa_message (reading_id, seq, client_message_id, question_enc, answer_enc,"
            + " provider, created_at, answered_at) values (?, ?, ?, ?, ?, ?, ?, ?)",
        id,
        seq,
        UUID.randomUUID(),
        new byte[] {1},
        answeredAt == null ? null : new byte[] {2},
        provider,
        Timestamp.from(at),
        answeredAt == null ? null : Timestamp.from(answeredAt));
  }

  @Test
  void questions_follow_ups_and_answers_land_on_their_vietnam_day() {
    UUID late = reading(LATE, "PAID", "TaiLoc", "ANSWERED", "CREDIT");
    message(late, 0, LATE, "groq", EARLY);
    UUID early = reading(EARLY, "FREE", "SuNghiep", "PENDING", null);
    message(early, 0, EARLY, null, null);
    message(late, 1, EARLY, "groq", EARLY.plusSeconds(4));

    DailyCounts questions = dashboard.daily(Metric.QUESTIONS, SINCE);
    assertThat(questions.total()).isEqualTo(2);
    assertThat(questions.byDay()).containsEntry(TODAY, 1L).containsEntry(TODAY.minusDays(1), 1L);
    assertThat(dashboard.daily(Metric.FOLLOW_UPS, SINCE).byDay()).containsEntry(TODAY, 1L);
    assertThat(dashboard.daily(Metric.ANSWERED, SINCE).byDay()).containsEntry(TODAY, 2L);
    assertThat(dashboard.daily(Metric.NOT_ANSWERED, SINCE).byDay())
        .containsEntry(TODAY, 1L)
        .doesNotContainKey(TODAY.minusDays(1));
  }

  @Test
  void statuses_kinds_topics_latency_and_recent_have_no_text() {
    UUID paid = reading(EARLY, "PAID", "TaiLoc", "ANSWERED", "CREDIT");
    message(paid, 0, EARLY, "groq", EARLY.plusSeconds(2));
    UUID admin = reading(EARLY.plusSeconds(1), "PAID", "TaiLoc", "FAILED", "ADMIN");
    message(admin, 0, EARLY.plusSeconds(1), "extractive", EARLY.plusSeconds(60));
    reading(EARLY.plusSeconds(2), "FREE", "SucKhoe", "REFUSED", null);
    reading(EARLY.plusSeconds(3), "FREE", "SucKhoe", "RETRYING", null);
    reading(EARLY.minusSeconds(40L * 86_400), "FREE", "GiaDao", "REFUSED", null);

    assertThat(dashboard.byStatus()).containsEntry("FAILED", 1L).containsEntry("RETRYING", 1L);
    assertThat(dashboard.refusedSince(VnDays.start(TODAY.minusDays(29)))).isEqualTo(1);
    assertThat(dashboard.byKindSince(VnDays.start(TODAY)))
        .containsEntry("paid", 1L)
        .containsEntry("admin", 1L)
        .containsEntry("free", 2L);
    assertThat(dashboard.byTopicSince(VnDays.start(TODAY)))
        .containsExactly(new TopicCount("SucKhoe", 2), new TopicCount("TaiLoc", 2));
    assertThat(dashboard.latencySince(VnDays.start(TODAY))).containsExactly(2000, 2000);
    List<RecentReading> recent = dashboard.recent(3);
    assertThat(recent).hasSize(3);
    assertThat(recent.get(2).id()).isEqualTo(admin);
    assertThat(recent.get(2).kind()).isEqualTo("admin");
    assertThat(dashboard.latencySince(VnDays.start(TODAY.plusDays(1)))).containsExactly(0, 0);
  }

  @Test
  void llm_usage_is_read_per_stored_day_with_the_provider_state() {
    jdbc.update(
        "insert into llm_usage (provider, day, requests, prompt_tokens, completion_tokens,"
            + " cost_micro_usd) values ('cerebras', ?, 3, 300, 100, 0), ('groq', ?, 5, 50, 20, 7),"
            + " ('groq', ?, 1, 1, 1, 1)",
        Date.valueOf(TODAY),
        Date.valueOf(TODAY),
        Date.valueOf(TODAY.minusDays(40)));
    jdbc.update(
        "insert into llm_provider_state (provider, exhausted_until) values ('groq', ?)",
        Timestamp.from(EARLY));

    DailyCounts requests = dashboard.llmDaily(LlmMetric.REQUESTS, TODAY.minusDays(59));
    assertThat(requests.total()).isEqualTo(9);
    assertThat(requests.byDay()).containsEntry(TODAY, 8L);
    assertThat(dashboard.llmDaily(LlmMetric.COST_MICRO_USD, TODAY).total()).isEqualTo(8);
    assertThat(dashboard.llmByProviderSince(TODAY.minusDays(29)))
        .containsExactly(
            new ProviderUsage("groq", 5, 50, 20, 7, EARLY),
            new ProviderUsage("cerebras", 3, 300, 100, 0, null));
  }

  @Test
  void feature_counters_add_up_per_day() {
    features.increment(Feature.CHART, TODAY);
    features.increment(Feature.CHART, TODAY);
    features.increment(Feature.CHART, TODAY.minusDays(1));
    features.increment(Feature.YEAR, TODAY);

    DailyCounts chart = features.counts(Feature.CHART, TODAY.minusDays(59));
    assertThat(chart.total()).isEqualTo(3);
    assertThat(chart.byDay()).containsEntry(TODAY, 2L).containsEntry(TODAY.minusDays(1), 1L);
    assertThat(features.counts(Feature.TODAY, TODAY).total()).isZero();
  }

  @Test
  void the_unanswered_list_filter_keeps_waiting_and_failed_readings() {
    reading(EARLY, "PAID", "TaiLoc", "ANSWERED", "CREDIT");
    UUID failed = reading(EARLY, "PAID", "TaiLoc", "REFUND_PENDING", "CREDIT");
    reading(EARLY, "FREE", "TaiLoc", "REFUSED", null);
    JdbcQaAdminRepository repo = new JdbcQaAdminRepository(jdbc);
    AdminCriteria c =
        new AdminCriteria(EARLY.minusSeconds(60), EARLY.plusSeconds(60), null, null, null, true);

    assertThat(repo.find(c, 0, 10)).extracting(AdminRow::readingId).containsExactly(failed);
    assertThat(repo.count(c)).isEqualTo(1);
  }
}
