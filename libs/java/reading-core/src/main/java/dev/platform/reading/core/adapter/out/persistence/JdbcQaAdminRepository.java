package dev.platform.reading.core.adapter.out.persistence;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaStatus;
import dev.platform.reading.core.application.qa.admin.AdminCriteria;
import dev.platform.reading.core.application.qa.admin.AdminKind;
import dev.platform.reading.core.application.qa.admin.AdminRow;
import dev.platform.reading.core.application.qa.admin.AdminSource;
import dev.platform.reading.core.application.qa.admin.AdminTurnRow;
import dev.platform.reading.core.application.qa.admin.AdminWindowRow;
import dev.platform.reading.core.application.qa.admin.QaAdminPort;
import dev.platform.reading.core.application.qa.admin.Rating;
import dev.platform.reading.core.application.qa.admin.Review;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

/**
 * The owner's read side of {@code qa_reading}/{@code qa_message} and the {@code qa_review} table
 * (reading-tuvi V9). Selects no subject, chart or prompt column.
 */
public class JdbcQaAdminRepository implements QaAdminPort {

  /** SQL form of {@link AdminSource#of}. */
  static final String SOURCE =
      "(case when r.answer_source is not null then r.answer_source"
          + " when r.refusal_reason is not null then 'refused'"
          + " when r.status in ('PENDING', 'RETRYING') then 'pending' else 'failed' end)";

  /** Answers that did not come from a model call: no latency. */
  private static final String NOT_MODEL = "('extractive', 'facts', 'cache')";

  private static final String ROW_SELECT =
      "select r.id, r.created_at, r.topic, r.kind, r.credit_source, r.status, r.refusal_reason,"
          + " r.answer_source, r.prompt_version, m.question_enc, m.provider,"
          + " (select count(*) from qa_message x where x.reading_id = r.id) as turns,"
          + " v.rating, v.note, v.reviewed_at"
          + " from qa_reading r"
          + " left join qa_message m on m.reading_id = r.id and m.seq = 0"
          + " left join qa_review v on v.reading_id = r.id";

  private static final RowMapper<AdminRow> ROW =
      (rs, n) -> {
        String rating = rs.getString("rating");
        Review review =
            rating == null
                ? null
                : new Review(
                    Rating.fromWire(rating), rs.getString("note"), instant(rs, "reviewed_at"));
        int version = rs.getInt("prompt_version");
        Integer promptVersion = rs.wasNull() ? null : version;
        return new AdminRow(
            rs.getObject("id", UUID.class),
            instant(rs, "created_at"),
            rs.getString("topic"),
            AdminKind.of(QaKind.valueOf(rs.getString("kind")), rs.getString("credit_source")),
            AdminSource.of(
                AnswerSource.fromWire(rs.getString("answer_source")),
                rs.getString("refusal_reason"),
                QaStatus.valueOf(rs.getString("status"))),
            rs.getString("status"),
            rs.getString("refusal_reason"),
            promptVersion,
            rs.getString("provider"),
            rs.getInt("turns"),
            rs.getBytes("question_enc"),
            review);
      };

  private static final RowMapper<AdminTurnRow> TURN =
      (rs, n) ->
          new AdminTurnRow(
              rs.getObject("reading_id", UUID.class),
              rs.getInt("seq"),
              rs.getBytes("question_enc"),
              rs.getBytes("answer_enc"),
              rs.getString("provider"),
              instant(rs, "created_at"),
              instant(rs, "answered_at"));

  private final JdbcTemplate jdbc;

  public JdbcQaAdminRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<AdminRow> find(AdminCriteria c, int offset, int limit) {
    List<Object> args = new ArrayList<>();
    String where = where(c, args);
    args.add(limit);
    args.add(offset);
    return jdbc.query(
        ROW_SELECT + where + " order by r.created_at desc, r.id desc limit ? offset ?",
        ROW,
        args.toArray());
  }

  @Override
  public int count(AdminCriteria c) {
    List<Object> args = new ArrayList<>();
    String where = where(c, args);
    Integer n =
        jdbc.queryForObject(
            "select count(*) from qa_reading r" + where, Integer.class, args.toArray());
    return n == null ? 0 : n;
  }

  private static String where(AdminCriteria c, List<Object> args) {
    StringBuilder sb = new StringBuilder(" where r.created_at >= ? and r.created_at < ?");
    args.add(ts(c.from()));
    args.add(ts(c.to()));
    if (c.topic() != null) {
      sb.append(" and r.topic = ?");
      args.add(c.topic());
    }
    if (c.source() != null) {
      sb.append(" and ").append(SOURCE).append(" = ?");
      args.add(c.source().wire());
    }
    if (c.kind() != null) {
      sb.append(
          switch (c.kind()) {
            case ADMIN -> " and r.credit_source = 'ADMIN'";
            case PAID -> " and r.kind = 'PAID' and r.credit_source is distinct from 'ADMIN'";
            case FREE -> " and r.kind = 'FREE' and r.credit_source is distinct from 'ADMIN'";
          });
    }
    if (c.unanswered()) {
      sb.append(" and r.status in ('PENDING', 'RETRYING', 'FAILED', 'REFUND_PENDING')");
    }
    return sb.toString();
  }

  @Override
  public Optional<AdminRow> findOne(UUID readingId) {
    return jdbc.query(ROW_SELECT + " where r.id = ?", ROW, readingId).stream().findFirst();
  }

  @Override
  public List<AdminTurnRow> turns(Collection<UUID> readingIds) {
    if (readingIds.isEmpty()) {
      return List.of();
    }
    return jdbc.query(
        con -> {
          PreparedStatement ps =
              con.prepareStatement(
                  "select reading_id, seq, question_enc, answer_enc, provider, created_at,"
                      + " answered_at from qa_message where reading_id = any(?)"
                      + " order by reading_id, seq");
          ps.setArray(1, con.createArrayOf("uuid", readingIds.toArray()));
          return ps;
        },
        TURN);
  }

  @Override
  public boolean saveReview(UUID readingId, Rating rating, String note, Instant at) {
    return jdbc.update(
            "insert into qa_review (reading_id, rating, note, reviewed_at)"
                + " select ?, ?, ?, ? where exists (select 1 from qa_reading where id = ?)"
                + " on conflict (reading_id) do update set rating = excluded.rating,"
                + " note = excluded.note, reviewed_at = excluded.reviewed_at",
            readingId,
            rating.wire(),
            note,
            ts(at),
            readingId)
        == 1;
  }

  @Override
  public AdminWindowRow window(Instant from, Instant to) {
    Map<AdminSource, Integer> counts = new EnumMap<>(AdminSource.class);
    jdbc.query(
        "select "
            + SOURCE
            + " as src, count(*) as n from qa_reading r"
            + " where r.created_at >= ? and r.created_at < ? group by 1",
        (RowCallbackHandler)
            rs -> {
              AdminSource s = AdminSource.fromWire(rs.getString("src"));
              if (s != null) {
                counts.put(s, rs.getInt("n"));
              }
            },
        ts(from),
        ts(to));
    Long[] latency = new Long[2];
    jdbc.query(
        "select avg(extract(epoch from (answered_at - created_at))) * 1000 as avg_ms,"
            + " percentile_cont(0.95) within group"
            + " (order by extract(epoch from (answered_at - created_at))) * 1000 as p95_ms"
            + " from qa_message where answered_at is not null and provider is not null"
            + " and provider not in "
            + NOT_MODEL
            + " and created_at >= ? and created_at < ?",
        (RowCallbackHandler)
            rs -> {
              latency[0] = millis(rs, "avg_ms");
              latency[1] = millis(rs, "p95_ms");
            },
        ts(from),
        ts(to));
    return new AdminWindowRow(counts, latency[0], latency[1]);
  }

  private static Long millis(ResultSet rs, String column) throws SQLException {
    double v = rs.getDouble(column);
    return rs.wasNull() ? null : Math.round(v);
  }

  private static Timestamp ts(Instant i) {
    return i == null ? null : Timestamp.from(i);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp t = rs.getTimestamp(column);
    return t == null ? null : t.toInstant();
  }
}
