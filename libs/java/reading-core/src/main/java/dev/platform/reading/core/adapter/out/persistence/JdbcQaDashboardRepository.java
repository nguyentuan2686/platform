package dev.platform.reading.core.adapter.out.persistence;

import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.admin.AdminKind;
import dev.platform.reading.core.application.qa.admin.QaDashboard.ProviderUsage;
import dev.platform.reading.core.application.qa.admin.QaDashboard.RecentReading;
import dev.platform.reading.core.application.qa.admin.QaDashboard.TopicCount;
import dev.platform.reading.core.application.qa.admin.QaDashboardPort;
import dev.platform.starter.stats.DailyCounts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

/**
 * The owner's dashboard aggregates over {@code qa_reading}, {@code qa_message}, {@code llm_usage}
 * and {@code llm_provider_state}. Selects no text, subject, chart or prompt column. Days of the Q&A
 * tables are Vietnam days; {@code llm_usage.day} is its stored UTC day.
 */
public class JdbcQaDashboardRepository implements QaDashboardPort {

  /** {@code from ... where ...}, the value and the timestamp of a metric. */
  private record Query(String fromWhere, String ts) {}

  private static final Map<Metric, Query> QUERIES =
      Map.of(
          Metric.QUESTIONS, new Query("from qa_reading r where true", "r.created_at"),
          Metric.FOLLOW_UPS, new Query("from qa_message m where m.seq > 0", "m.created_at"),
          Metric.ANSWERED,
              new Query("from qa_message m where m.answered_at is not null", "m.answered_at"),
          Metric.NOT_ANSWERED,
              new Query("from qa_reading r where r.status <> 'ANSWERED'", "r.created_at"));

  /** Answers that did not come from a model call: no latency. */
  private static final String NOT_MODEL = "('extractive', 'facts', 'cache')";

  private static final String KIND =
      "(case when credit_source = 'ADMIN' then 'admin' when kind = 'FREE' then 'free'"
          + " else 'paid' end)";

  private final JdbcTemplate jdbc;

  public JdbcQaDashboardRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public DailyCounts daily(Metric metric, Instant since) {
    Query q = QUERIES.get(metric);
    Map<LocalDate, Long> byDay = new HashMap<>();
    jdbc.query(
        "select ("
            + q.ts()
            + " at time zone 'Asia/Ho_Chi_Minh')::date as day, count(*) as n "
            + q.fromWhere()
            + " and "
            + q.ts()
            + " >= ? group by 1",
        (RowCallbackHandler) rs -> byDay.put(rs.getObject("day", LocalDate.class), rs.getLong("n")),
        ts(since));
    Long total = jdbc.queryForObject("select count(*) " + q.fromWhere(), Long.class);
    return new DailyCounts(total == null ? 0 : total, byDay);
  }

  @Override
  public DailyCounts llmDaily(LlmMetric metric, LocalDate since) {
    String column = metric == LlmMetric.REQUESTS ? "requests" : "cost_micro_usd";
    Map<LocalDate, Long> byDay = new HashMap<>();
    jdbc.query(
        "select day, sum(" + column + ") as n from llm_usage where day >= ? group by day",
        (RowCallbackHandler) rs -> byDay.put(rs.getObject("day", LocalDate.class), rs.getLong("n")),
        since);
    Long total =
        jdbc.queryForObject("select coalesce(sum(" + column + "), 0) from llm_usage", Long.class);
    return new DailyCounts(total == null ? 0 : total, byDay);
  }

  @Override
  public Map<String, Long> byStatus() {
    Map<String, Long> out = new HashMap<>();
    jdbc.query(
        "select status, count(*) as n from qa_reading"
            + " where status in ('PENDING', 'RETRYING', 'FAILED', 'REFUND_PENDING') group by status",
        (RowCallbackHandler) rs -> out.put(rs.getString("status"), rs.getLong("n")));
    return out;
  }

  @Override
  public long refusedSince(Instant since) {
    Long n =
        jdbc.queryForObject(
            "select count(*) from qa_reading where status = 'REFUSED' and created_at >= ?",
            Long.class,
            ts(since));
    return n == null ? 0 : n;
  }

  @Override
  public Map<String, Long> byKindSince(Instant since) {
    Map<String, Long> out = new HashMap<>();
    jdbc.query(
        "select " + KIND + " as k, count(*) as n from qa_reading where created_at >= ? group by 1",
        (RowCallbackHandler) rs -> out.put(rs.getString("k"), rs.getLong("n")),
        ts(since));
    return out;
  }

  @Override
  public List<TopicCount> byTopicSince(Instant since) {
    return jdbc.query(
        "select topic, count(*) as n from qa_reading where created_at >= ?"
            + " group by topic order by n desc, topic",
        (rs, i) -> new TopicCount(rs.getString("topic"), rs.getLong("n")),
        ts(since));
  }

  @Override
  public long[] latencySince(Instant since) {
    long[] out = new long[2];
    jdbc.query(
        "select avg(extract(epoch from (answered_at - created_at))) * 1000 as avg_ms,"
            + " percentile_cont(0.95) within group"
            + " (order by extract(epoch from (answered_at - created_at))) * 1000 as p95_ms"
            + " from qa_message where answered_at is not null and provider is not null"
            + " and provider not in "
            + NOT_MODEL
            + " and created_at >= ?",
        (RowCallbackHandler)
            rs -> {
              out[0] = Math.round(rs.getDouble("avg_ms"));
              out[1] = Math.round(rs.getDouble("p95_ms"));
            },
        ts(since));
    return out;
  }

  @Override
  public List<ProviderUsage> llmByProviderSince(LocalDate since) {
    return jdbc.query(
        "select u.provider, sum(u.requests) as req, sum(u.prompt_tokens) as pt,"
            + " sum(u.completion_tokens) as ct, sum(u.cost_micro_usd) as cost, s.exhausted_until"
            + " from llm_usage u left join llm_provider_state s on s.provider = u.provider"
            + " where u.day >= ? group by u.provider, s.exhausted_until"
            + " order by req desc, u.provider",
        (rs, i) ->
            new ProviderUsage(
                rs.getString("provider"),
                rs.getLong("req"),
                rs.getLong("pt"),
                rs.getLong("ct"),
                rs.getLong("cost"),
                instant(rs, "exhausted_until")),
        since);
  }

  @Override
  public List<RecentReading> recent(int limit) {
    return jdbc.query(
        "select id, kind, credit_source, topic, status, created_at, answered_at from qa_reading"
            + " order by created_at desc, id desc limit ?",
        (rs, i) ->
            new RecentReading(
                rs.getObject("id", UUID.class),
                AdminKind.of(QaKind.valueOf(rs.getString("kind")), rs.getString("credit_source"))
                    .wire(),
                rs.getString("topic"),
                rs.getString("status"),
                instant(rs, "created_at"),
                instant(rs, "answered_at")),
        limit);
  }

  private static Timestamp ts(Instant i) {
    return Timestamp.from(i);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp t = rs.getTimestamp(column);
    return t == null ? null : t.toInstant();
  }
}
