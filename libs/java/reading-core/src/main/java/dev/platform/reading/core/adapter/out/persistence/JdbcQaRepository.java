package dev.platform.reading.core.adapter.out.persistence;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaReading;
import dev.platform.reading.core.application.qa.QaRepositoryPort;
import dev.platform.reading.core.application.qa.QaStatus;
import dev.platform.reading.core.domain.qa.RefusalReason;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

/** {@code qa_reading} and {@code qa_message}; joins the caller's transaction when there is one. */
public class JdbcQaRepository implements QaRepositoryPort {

  private static final String READING_COLUMNS =
      "id, subject_kind, subject_id, kind, topic, lang, chart_hash, status, refusal_reason,"
          + " credit_source, attempts, next_attempt_at, retry_until, last_error, created_at,"
          + " answered_at, refunded_at, answer_source, relative_id, relative_label, relation";

  /** SQL form of {@code QaReading.refundedAfterOutcome()}: a model refusal or extractive answer. */
  private static final String REFUNDED_AFTER_OUTCOME =
      "(status = 'REFUSED' or (status = 'ANSWERED' and answer_source in ('extractive', 'facts')))";

  /** SQL form of {@code QaReading.owed()}: still owed an answer or a refund, never deletable. */
  private static final String OWED =
      "(status in "
          + list(QaStatus.IN_PROGRESS)
          + " or (kind = 'PAID' and "
          + REFUNDED_AFTER_OUTCOME
          + " and credit_source is not null and refunded_at is null))";

  /**
   * FREE chats that used a free chat: pending, or answered by a model. A refusal or redirect (by
   * the guard, the scope or the model), an answer compiled from the knowledge base and a reading
   * for a relative (read on a family pass, never the caller's free chats) never do.
   */
  private static final String COUNTED_FREE =
      " kind = 'FREE' and (status = 'PENDING'"
          + " or (status = 'ANSWERED' and coalesce(answer_source, 'llm') = 'llm'))"
          + " and created_at >= ? and relative_id is null";

  /**
   * FREE chats in flight or that called a model, whatever the user was shown (an answer, a model
   * refusal, a knowledge-base answer after a decline, a filter failure): the global provider-spend
   * cap and the per-subject/per-chart abuse limit. An answer made without any model call (every
   * provider exhausted) costs nothing and is not counted.
   */
  private static final String COUNTED_FREE_MODEL =
      " kind = 'FREE' and (status = 'PENDING' or model_called) and created_at >= ?";

  private static final RowMapper<QaReading> READING =
      (rs, n) ->
          new QaReading(
              rs.getObject("id", UUID.class),
              rs.getString("subject_kind"),
              rs.getObject("subject_id", UUID.class),
              QaKind.valueOf(rs.getString("kind")),
              rs.getString("topic"),
              rs.getString("lang"),
              rs.getString("chart_hash"),
              QaStatus.valueOf(rs.getString("status")),
              rs.getString("refusal_reason"),
              rs.getString("credit_source"),
              rs.getInt("attempts"),
              instant(rs, "next_attempt_at"),
              instant(rs, "retry_until"),
              rs.getString("last_error"),
              instant(rs, "created_at"),
              instant(rs, "answered_at"),
              instant(rs, "refunded_at"),
              AnswerSource.fromWire(rs.getString("answer_source")),
              rs.getObject("relative_id", UUID.class),
              rs.getString("relative_label"),
              rs.getString("relation"));

  private static final RowMapper<StoredMessage> MESSAGE =
      (rs, n) ->
          new StoredMessage(
              rs.getObject("reading_id", UUID.class),
              rs.getInt("seq"),
              rs.getObject("client_message_id", UUID.class),
              rs.getBytes("question_enc"),
              rs.getBytes("answer_enc"),
              rs.getBytes("prompt_enc"),
              instant(rs, "created_at"),
              instant(rs, "answered_at"));

  private static final String MESSAGE_COLUMNS =
      "reading_id, seq, client_message_id, question_enc, answer_enc, prompt_enc, created_at,"
          + " answered_at";

  private final JdbcTemplate jdbc;

  /** Written to {@code qa_reading.prompt_version} at insert; null: the column is not written. */
  private final Integer promptVersion;

  /** For a site whose schema has no {@code prompt_version} column. */
  public JdbcQaRepository(JdbcTemplate jdbc) {
    this(jdbc, null);
  }

  /** Records {@code promptVersion} (the site's current prompt version) on every new reading. */
  public JdbcQaRepository(JdbcTemplate jdbc, Integer promptVersion) {
    this.jdbc = jdbc;
    this.promptVersion = promptVersion;
  }

  @Override
  public boolean insert(QaReading r, NewMessage first) {
    boolean versioned = promptVersion != null;
    Object[] base = {
      r.id(),
      r.subjectKind(),
      r.subjectId(),
      r.kind().name(),
      r.topicKey(),
      r.lang(),
      r.chartHash(),
      r.status().name(),
      r.refusalReason(),
      ts(r.createdAt()),
      r.relativeId(),
      r.relativeLabel(),
      r.relation()
    };
    Object[] args = base;
    if (versioned) {
      args = Arrays.copyOf(base, base.length + 1);
      args[base.length] = promptVersion;
    }
    int rows =
        jdbc.update(
            "insert into qa_reading (id, subject_kind, subject_id, kind, topic, lang, chart_hash,"
                + " status, refusal_reason, created_at, relative_id, relative_label, relation"
                + (versioned ? ", prompt_version" : "")
                + ") values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?"
                + (versioned ? ", ?" : "")
                + ") on conflict (id) do nothing",
            args);
    if (rows == 0) {
      return false;
    }
    if (!insertMessage(r.id(), first, r.createdAt())) {
      throw new IllegalStateException("first message id already used");
    }
    return true;
  }

  @Override
  public Optional<QaReading> find(UUID id) {
    return jdbc
        .query("select " + READING_COLUMNS + " from qa_reading where id = ?", READING, id)
        .stream()
        .findFirst();
  }

  @Override
  public Optional<QaReading> findForUpdate(UUID id) {
    return jdbc
        .query(
            "select " + READING_COLUMNS + " from qa_reading where id = ? for update", READING, id)
        .stream()
        .findFirst();
  }

  @Override
  public boolean deleteUncharged(UUID id) {
    return jdbc.update(
            "delete from qa_reading where id = ? and status = 'PENDING' and credit_source is null",
            id)
        == 1;
  }

  /** {@code and status in (...)} for the statuses a reading may move to {@code target} from. */
  private static String from(QaStatus target) {
    return " and status in " + list(target.allowedFrom());
  }

  private static String list(Set<QaStatus> statuses) {
    return statuses.stream()
        .map(s -> "'" + s.name() + "'")
        .collect(Collectors.joining(", ", "(", ")"));
  }

  @Override
  public boolean markCharged(UUID id, String creditSource) {
    return jdbc.update(
            "update qa_reading set credit_source = ? where id = ? and status = 'PENDING'",
            creditSource,
            id)
        == 1;
  }

  @Override
  public boolean markRefundPending(UUID id, String lastError) {
    return markRefundPending(id, lastError, null);
  }

  @Override
  public boolean markRefundPending(UUID id, String lastError, Instant notBefore) {
    return refundPending(id, lastError, notBefore, null);
  }

  @Override
  public boolean markRefundPendingClaimed(UUID id, UUID claim, String lastError) {
    return refundPending(id, lastError, null, claim);
  }

  /** {@code next_attempt_at} is when the refund may first be tried (null: at once). */
  private boolean refundPending(UUID id, String lastError, Instant notBefore, UUID claim) {
    boolean changed =
        jdbc.update(
                "update qa_reading set status = 'REFUND_PENDING', last_error = ?,"
                    + " next_attempt_at = ?, claim_token = null where id = ?"
                    + from(QaStatus.REFUND_PENDING)
                    // a refusal or extractive answer whose refund is already recorded never goes
                    // back to pending; a model answer never does
                    + " and (status <> 'REFUSED' or refunded_at is null)"
                    + " and (status <> 'ANSWERED' or (answer_source in ('extractive', 'facts')"
                    + " and refunded_at is null))"
                    + fence(claim),
                args(claim, lastError, ts(notBefore), id))
            == 1;
    if (changed) {
      // a refund never needs the prompt
      dropPrompt(id);
    }
    return changed;
  }

  /** {@code and claim_token = ?} when the write is made by a claim holder. */
  private static String fence(UUID claim) {
    return claim == null ? "" : " and claim_token = ?";
  }

  private static Object[] args(UUID claim, Object... args) {
    if (claim == null) {
      return args;
    }
    Object[] all = java.util.Arrays.copyOf(args, args.length + 1);
    all[args.length] = claim;
    return all;
  }

  private void dropPrompt(UUID id) {
    jdbc.update("update qa_message set prompt_enc = null where reading_id = ?", id);
  }

  @Override
  public boolean markRefused(UUID id, RefusalReason reason) {
    boolean changed =
        jdbc.update(
                "update qa_reading set status = 'REFUSED', refusal_reason = ?,"
                    + " claim_token = null where id = ?"
                    + from(QaStatus.REFUSED),
                reason.name(),
                id)
            == 1;
    if (changed) {
      dropPrompt(id);
    }
    return changed;
  }

  @Override
  public boolean recordRefund(UUID id, Instant at) {
    return jdbc.update(
            "update qa_reading set refunded_at = ? where id = ? and "
                + REFUNDED_AFTER_OUTCOME
                + " and refunded_at is null",
            ts(at),
            id)
        == 1;
  }

  @Override
  public boolean recordNotCharged(UUID id) {
    return jdbc.update(
            "update qa_reading set credit_source = null, last_error = 'refund:not_charged'"
                + " where id = ? and "
                + REFUNDED_AFTER_OUTCOME
                + " and refunded_at is null",
            id)
        == 1;
  }

  @Override
  public boolean markRetrying(
      UUID id, int attempts, Instant nextAttemptAt, Instant retryUntil, String lastError) {
    return retrying(id, attempts, nextAttemptAt, retryUntil, lastError, null);
  }

  @Override
  public boolean markRetryingClaimed(
      UUID id,
      UUID claim,
      int attempts,
      Instant nextAttemptAt,
      Instant retryUntil,
      String lastError) {
    return retrying(id, attempts, nextAttemptAt, retryUntil, lastError, claim);
  }

  private boolean retrying(
      UUID id,
      int attempts,
      Instant nextAttemptAt,
      Instant retryUntil,
      String lastError,
      UUID claim) {
    return jdbc.update(
            "update qa_reading set status = 'RETRYING', attempts = ?, next_attempt_at = ?,"
                + " retry_until = ?, last_error = ?, claim_token = null where id = ?"
                + from(QaStatus.RETRYING)
                + fence(claim),
            args(claim, attempts, ts(nextAttemptAt), ts(retryUntil), lastError, id))
        == 1;
  }

  @Override
  public boolean markFailed(UUID id, String lastError) {
    return failed(id, lastError, null);
  }

  @Override
  public boolean markFailedClaimed(UUID id, UUID claim, String lastError) {
    return failed(id, lastError, claim);
  }

  private boolean failed(UUID id, String lastError, UUID claim) {
    boolean changed =
        jdbc.update(
                "update qa_reading set status = 'FAILED', last_error = ?, claim_token = null"
                    + " where id = ?"
                    + from(QaStatus.FAILED)
                    + fence(claim),
                args(claim, lastError, id))
            == 1;
    if (changed) {
      dropPrompt(id);
    }
    return changed;
  }

  @Override
  public boolean markAnswered(UUID id, Instant at, AnswerSource source) {
    return answered(id, at, source, null);
  }

  @Override
  public boolean markAnsweredClaimed(UUID id, UUID claim, Instant at) {
    // the retry job stores model answers only
    return answered(id, at, AnswerSource.LLM, claim);
  }

  private boolean answered(UUID id, Instant at, AnswerSource source, UUID claim) {
    return jdbc.update(
            "update qa_reading set status = 'ANSWERED', answered_at = ?, answer_source = ?,"
                + " next_attempt_at = null, claim_token = null where id = ?"
                + from(QaStatus.ANSWERED)
                + fence(claim),
            args(claim, ts(at), source.wire(), id))
        == 1;
  }

  @Override
  public boolean answerMessage(
      UUID readingId,
      int seq,
      byte[] answerEnc,
      String provider,
      List<String> usedKeys,
      Instant at) {
    return jdbc.update(
            con -> {
              var ps =
                  con.prepareStatement(
                      "update qa_message set answer_enc = ?, provider = ?, used_keys = ?,"
                          + " answered_at = ?, prompt_enc = null"
                          + " where reading_id = ? and seq = ? and answer_enc is null");
              ps.setBytes(1, answerEnc);
              ps.setString(2, provider);
              ps.setArray(3, con.createArrayOf("text", usedKeys.toArray()));
              ps.setTimestamp(4, ts(at));
              ps.setObject(5, readingId);
              ps.setInt(6, seq);
              return ps;
            })
        == 1;
  }

  @Override
  public List<StoredMessage> messages(UUID readingId) {
    return jdbc.query(
        "select " + MESSAGE_COLUMNS + " from qa_message where reading_id = ? order by seq",
        MESSAGE,
        readingId);
  }

  @Override
  public Optional<StoredMessage> messageByClientId(UUID clientMessageId) {
    return jdbc
        .query(
            "select " + MESSAGE_COLUMNS + " from qa_message where client_message_id = ?",
            MESSAGE,
            clientMessageId)
        .stream()
        .findFirst();
  }

  @Override
  public boolean insertMessage(UUID readingId, NewMessage m, Instant at) {
    return jdbc.update(
            "insert into qa_message (reading_id, seq, client_message_id, question_enc,"
                + " prompt_enc, created_at) values (?, ?, ?, ?, ?, ?) on conflict do nothing",
            readingId,
            m.seq(),
            m.clientMessageId(),
            m.questionEnc(),
            m.promptEnc(),
            ts(at))
        == 1;
  }

  @Override
  public boolean deleteUnansweredMessage(UUID readingId, int seq) {
    return jdbc.update(
            "delete from qa_message where reading_id = ? and seq = ? and seq > 0"
                + " and answer_enc is null",
            readingId,
            seq)
        == 1;
  }

  @Override
  public int countFreeBySubject(UUID subjectId, Instant since) {
    return count("subject_id = ? and" + COUNTED_FREE, subjectId, ts(since))
        + freeFollowUps("r.subject_id = ? and ", false, subjectId, ts(since))
        + number(
            "select count(*) from qa_free_deleted where subject_id = ? and created_at >= ?",
            subjectId,
            ts(since));
  }

  @Override
  public int countFreeByChart(String chartHash, Instant since) {
    return count("chart_hash = ? and" + COUNTED_FREE, chartHash, ts(since))
        + freeFollowUps("r.chart_hash = ? and ", false, chartHash, ts(since))
        + number(
            "select count(*) from qa_free_deleted where chart_hash = ? and created_at >= ?",
            chartHash,
            ts(since));
  }

  @Override
  public int countFreeGlobal(Instant since) {
    return count(COUNTED_FREE_MODEL, ts(since))
        + freeFollowUps("", true, ts(since))
        + freeCalls("", ts(since));
  }

  @Override
  public int countFreeModelBySubject(UUID subjectId, Instant since) {
    return count("subject_id = ? and" + COUNTED_FREE_MODEL, subjectId, ts(since))
        + freeFollowUps("r.subject_id = ? and ", true, subjectId, ts(since))
        + freeCalls("subject_id = ? and ", subjectId, ts(since));
  }

  @Override
  public int countFreeModelByChart(String chartHash, Instant since) {
    return count("chart_hash = ? and" + COUNTED_FREE_MODEL, chartHash, ts(since))
        + freeFollowUps("r.chart_hash = ? and ", true, chartHash, ts(since))
        + freeCalls("chart_hash = ? and ", chartHash, ts(since));
  }

  @Override
  public void markModelCalled(UUID id) {
    jdbc.update("update qa_reading set model_called = true where id = ?", id);
  }

  @Override
  public void recordFreeFollowUpCall(UUID readingId, Instant at) {
    jdbc.update(
        "insert into qa_free_call (reading_id, subject_id, chart_hash, created_at)"
            + " select id, subject_id, chart_hash, ? from qa_reading where id = ? and kind = 'FREE'",
        ts(at),
        readingId);
  }

  @Override
  public boolean freeUsedBefore(UUID subjectId, String chartHash, Instant since) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists (select 1 from qa_free_seen where key in (?, ?) and first_at < ?)",
            Boolean.class,
            "s:" + subjectId,
            chartHash == null ? "s:" + subjectId : "c:" + chartHash,
            ts(since)));
  }

  @Override
  public void markFreeUsed(UUID subjectId, String chartHash, Instant at) {
    jdbc.update(
        "insert into qa_free_seen (key, first_at) values (?, ?), (?, ?)"
            + " on conflict (key) do nothing",
        "s:" + subjectId,
        ts(at),
        "c:" + chartHash,
        ts(at));
  }

  private int count(String where, Object... args) {
    return number("select count(*) from qa_reading where " + where, args);
  }

  /**
   * Follow-ups asked since the last argument on FREE readings matching {@code where} (prefix ending
   * in {@code and}); {@code pendingOnly}: only those still waiting for the model.
   */
  private int freeFollowUps(String where, boolean pendingOnly, Object... args) {
    return number(
        "select count(*) from qa_message m join qa_reading r on r.id = m.reading_id where "
            + where
            + "r.kind = 'FREE' and m.seq > 0"
            + (pendingOnly ? " and m.answer_enc is null" : " and r.relative_id is null")
            + " and m.created_at >= ?",
        args);
  }

  /** Free follow-up model calls since the last argument matching {@code where}. */
  private int freeCalls(String where, Object... args) {
    return number("select count(*) from qa_free_call where " + where + "created_at >= ?", args);
  }

  private int number(String sql, Object... args) {
    Integer n = jdbc.queryForObject(sql, Integer.class, args);
    return n == null ? 0 : n;
  }

  @Override
  public void lockChart(String chartHash) {
    jdbc.query(
        "select pg_advisory_xact_lock(hashtext(?))", (RowCallbackHandler) rs -> {}, chartHash);
  }

  @Override
  public List<Listed> listBySubject(UUID subjectId, int limit) {
    return jdbc.query(
        "select "
            + READING_COLUMNS
            + ", (select count(*) from qa_message m where m.reading_id = r.id and m.seq > 0)"
            + " as follow_ups, (select m.question_enc from qa_message m where m.reading_id = r.id"
            + " and m.seq = 0) as first_question_enc from qa_reading r where subject_id = ?"
            + " order by created_at desc limit ?",
        (rs, n) ->
            new Listed(
                READING.mapRow(rs, n), rs.getInt("follow_ups"), rs.getBytes("first_question_enc")),
        subjectId,
        limit);
  }

  @Override
  public int countFollowUps(UUID readingId) {
    Integer n =
        jdbc.queryForObject(
            "select count(*) from qa_message where reading_id = ? and seq > 0",
            Integer.class,
            readingId);
    return n == null ? 0 : n;
  }

  @Override
  public int countRefusedSince(UUID subjectId, Instant since) {
    Integer n =
        jdbc.queryForObject(
            "select count(*) from qa_reading where subject_id = ? and status = 'REFUSED'"
                + " and created_at >= ?",
            Integer.class,
            subjectId,
            java.sql.Timestamp.from(since));
    return n == null ? 0 : n;
  }

  @Override
  public boolean anyInProgress(UUID subjectId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists (select 1 from qa_reading where subject_id = ? and " + OWED + ")",
            Boolean.class,
            subjectId));
  }

  @Override
  public int deleteSettledBySubject(UUID subjectId) {
    // the free chats counted today stay counted: deleting the history must not give the day's
    // free chats back (found 2026-12-11)
    jdbc.update(
        "insert into qa_free_deleted (subject_id, chart_hash, created_at)"
            + " select subject_id, chart_hash, created_at from qa_reading where subject_id = ? and"
            + COUNTED_FREE
            + " and not "
            + OWED
            + " union all select r.subject_id, r.chart_hash, m.created_at from qa_message m"
            + " join qa_reading r on r.id = m.reading_id where r.subject_id = ?"
            + " and r.kind = 'FREE' and r.relative_id is null and m.seq > 0 and m.created_at >= ?"
            + " and not "
            + OWED,
        subjectId,
        ts(Instant.EPOCH),
        subjectId,
        ts(Instant.EPOCH));
    // one statement: the tombstones commit with the delete, so a deleted PAID id is never both
    // gone from qa_reading and missing from qa_deleted_reading
    Integer n =
        jdbc.queryForObject(
            "with gone as (delete from qa_reading where subject_id = ? and not "
                + OWED
                + " returning id, subject_id, kind),"
                + " tomb as (insert into qa_deleted_reading (id, subject_id)"
                + " select id, subject_id from gone where kind = 'PAID'"
                + " on conflict (id) do nothing returning 1)"
                + " select count(*) from gone",
            Integer.class,
            subjectId);
    return n == null ? 0 : n;
  }

  @Override
  public boolean deletedPaid(UUID id) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists (select 1 from qa_deleted_reading where id = ?)", Boolean.class, id));
  }

  @Override
  public int moveGuestReadings(UUID guestId, UUID accountId) {
    // one statement over the guest rows only: nothing but the subject changes, so the OWED and
    // status invariants of every moved reading are exactly what they were
    int moved =
        jdbc.update(
            "update qa_reading set subject_kind = 'account', subject_id = ?"
                + " where subject_kind = 'guest' and subject_id = ?",
            accountId,
            guestId);
    // the guest's free follow-up calls count toward the account's model call limit from now on
    jdbc.update("update qa_free_call set subject_id = ? where subject_id = ?", accountId, guestId);
    return moved;
  }

  // ---------------------------------------------------------------- jobs

  @Override
  public Optional<QaReading> claimNextDue(Instant now, Instant leaseUntil, UUID claim) {
    return claim(
        QaStatus.RETRYING, "next_attempt_at <= ?", "next_attempt_at", now, leaseUntil, claim);
  }

  @Override
  public Optional<QaReading> claimNextRefund(Instant now, Instant leaseUntil, UUID claim) {
    return claim(
        QaStatus.REFUND_PENDING,
        "(next_attempt_at is null or next_attempt_at <= ?)",
        "created_at",
        now,
        leaseUntil,
        claim);
  }

  /**
   * One statement: lock the first due row no other replica has locked ({@code SKIP LOCKED}), set
   * its lease end and claim token and return it. A concurrent claimer either skips the locked row
   * or, once this commits, no longer finds it due; a later claimer (after the lease) replaces the
   * token, so the earlier holder's fenced writes no longer apply.
   */
  private Optional<QaReading> claim(
      QaStatus status, String due, String order, Instant now, Instant leaseUntil, UUID claim) {
    // a MATERIALIZED CTE: the locking select runs exactly once. The "id in (subquery)" form can
    // be re-run per outer row and then lock and lease a second row it never returns.
    return jdbc
        .query(
            "with next as materialized (select id from qa_reading where status = '"
                + status.name()
                + "' and "
                + due
                + " order by "
                + order
                + " limit 1 for update skip locked)"
                + " update qa_reading q set next_attempt_at = ?, claim_token = ?"
                + " from next where q.id = next.id returning q.*",
            READING,
            ts(now),
            ts(leaseUntil),
            claim)
        .stream()
        .findFirst();
  }

  @Override
  public int requeueStalePending(Instant olderThan, Instant now, Duration retryWindow) {
    return jdbc.update(
        "update qa_reading set status = 'RETRYING', attempts = greatest(attempts, 1),"
            + " next_attempt_at = ?,"
            + " retry_until = coalesce(retry_until, created_at + ? * interval '1 second'),"
            + " last_error = 'stale_pending'"
            + " where kind = 'PAID' and credit_source is not null and created_at < ?"
            + " and status = 'PENDING'",
        ts(now),
        retryWindow.toSeconds(),
        ts(olderThan));
  }

  @Override
  public List<UUID> unrefundedRefusals(Instant olderThan, int limit) {
    return jdbc.query(
        "select id from qa_reading where kind = 'PAID' and "
            + REFUNDED_AFTER_OUTCOME
            + " and credit_source is not null and refunded_at is null and created_at < ?"
            + " order by created_at limit ?",
        (rs, n) -> rs.getObject("id", UUID.class),
        ts(olderThan),
        limit);
  }

  @Override
  public List<QaReading> staleUncharged(Instant olderThan, int limit) {
    return jdbc.query(
        "select "
            + READING_COLUMNS
            + " from qa_reading where status = 'PENDING' and credit_source is null"
            + " and created_at < ? order by created_at limit ?",
        READING,
        ts(olderThan),
        limit);
  }

  @Override
  public boolean markRefunded(UUID id, UUID claim, Instant at) {
    boolean changed =
        jdbc.update(
                "update qa_reading set status = 'REFUNDED', refunded_at = ?,"
                    + " next_attempt_at = null, claim_token = null where id = ?"
                    + from(QaStatus.REFUNDED)
                    + fence(claim),
                args(claim, ts(at), id))
            == 1;
    if (changed) {
      dropPrompt(id);
    }
    return changed;
  }

  @Override
  public int purgeFree(Instant before) {
    jdbc.update("delete from qa_free_call where created_at < ?", ts(before));
    jdbc.update("delete from qa_free_deleted where created_at < ?", ts(before));
    return jdbc.update(
        "delete from qa_reading where kind = 'FREE' and created_at < ? and not " + OWED,
        ts(before));
  }

  @Override
  public int purgeCache(Instant before) {
    return jdbc.update("delete from qa_answer_cache where created_at < ?", ts(before));
  }

  private static Timestamp ts(Instant i) {
    return i == null ? null : Timestamp.from(i);
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp t = rs.getTimestamp(column);
    return t == null ? null : t.toInstant();
  }
}
