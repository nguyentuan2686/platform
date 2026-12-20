package dev.platform.reading.core.application.qa;

import java.time.Instant;
import java.util.UUID;

/**
 * One {@code qa_reading} row. {@code subjectKind} is {@code guest} or {@code account}; {@code
 * chartHash} is empty for questions refused before the chart was cast; {@code lastError} holds a
 * code only ({@code all_providers_exhausted}, {@code filter:<rule>}, {@code executor_full}, ...);
 * {@code answerSource} is set once the first message is answered (null before).
 */
public record QaReading(
    UUID id,
    String subjectKind,
    UUID subjectId,
    QaKind kind,
    String topicKey,
    String lang,
    String chartHash,
    QaStatus status,
    String refusalReason,
    String creditSource,
    int attempts,
    Instant nextAttemptAt,
    Instant retryUntil,
    String lastError,
    Instant createdAt,
    Instant answeredAt,
    Instant refundedAt,
    AnswerSource answerSource,
    UUID relativeId,
    String relativeLabel,
    String relation) {

  /**
   * identity-svc's consume source for an admin account's question (never charged). Stored in {@code
   * credit_source}, it marks the readings an admin made, so stats and reviews can leave them out
   * ({@code credit_source = 'ADMIN'}).
   */
  public static final String ADMIN_SOURCE = "ADMIN";

  /** Asked by an admin account (not charged); see {@link #ADMIN_SOURCE}. */
  public boolean admin() {
    return ADMIN_SOURCE.equals(creditSource);
  }

  /**
   * Still owed an answer or a refund, so never deletable: {@link QaStatus#IN_PROGRESS}, or a
   * charged PAID reading that is refunded after its outcome is stored (a model refusal, an
   * extractive answer) whose refund has not been recorded yet. The JDBC adapter mirrors this
   * predicate in SQL.
   */
  public boolean owed() {
    return QaStatus.IN_PROGRESS.contains(status)
        || (kind == QaKind.PAID
            && refundedAfterOutcome()
            && creditSource != null
            && refundedAt == null);
  }

  /** A model refusal or an extractive answer: the credit goes back once it is stored. */
  public boolean refundedAfterOutcome() {
    return status == QaStatus.REFUSED || (status == QaStatus.ANSWERED && extractive());
  }

  /**
   * The delivered answer came from the knowledge base (or the chart facts), without a model. Stays
   * true when a failed refund later moves the status ({@code REFUND_PENDING}, {@code REFUNDED},
   * {@code FAILED}): what the user was shown does not change with the refund.
   */
  public boolean extractive() {
    return answerSource != null && answerSource != AnswerSource.LLM;
  }

  public QaReading withAnswerSource(AnswerSource source) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        refusalReason,
        creditSource,
        attempts,
        nextAttemptAt,
        retryUntil,
        lastError,
        createdAt,
        answeredAt,
        refundedAt,
        source,
        relativeId,
        relativeLabel,
        relation);
  }

  /** A new reading in {@code status}, created at {@code now}. */
  public static QaReading create(
      UUID id,
      IdentitySubject subject,
      QaKind kind,
      String topicKey,
      String lang,
      String chartHash,
      QaStatus status,
      String refusalReason,
      Instant now) {
    return new QaReading(
        id,
        subject.kind(),
        subject.id(),
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        refusalReason,
        null,
        0,
        null,
        null,
        null,
        now,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** A row on the caller's own chart (no relative). */
  public QaReading(
      UUID id,
      String subjectKind,
      UUID subjectId,
      QaKind kind,
      String topicKey,
      String lang,
      String chartHash,
      QaStatus status,
      String refusalReason,
      String creditSource,
      int attempts,
      Instant nextAttemptAt,
      Instant retryUntil,
      String lastError,
      Instant createdAt,
      Instant answeredAt,
      Instant refundedAt,
      AnswerSource answerSource) {
    this(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        refusalReason,
        creditSource,
        attempts,
        nextAttemptAt,
        retryUntil,
        lastError,
        createdAt,
        answeredAt,
        refundedAt,
        answerSource,
        null,
        null,
        null);
  }

  /** Read on a relative's chart (null id: the caller's own; label and relation are dropped). */
  public QaReading withRelative(UUID relative, String label, String relationCode) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        refusalReason,
        creditSource,
        attempts,
        nextAttemptAt,
        retryUntil,
        lastError,
        createdAt,
        answeredAt,
        refundedAt,
        answerSource,
        relative,
        relative == null ? null : label,
        relative == null ? null : relationCode);
  }

  /** Redacted: the relative's label is a name. */
  @Override
  public String toString() {
    return "QaReading[id="
        + id
        + ", kind="
        + kind
        + ", topic="
        + topicKey
        + ", status="
        + status
        + ", relativeId="
        + relativeId
        + "]";
  }

  public QaReading withStatus(QaStatus s) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        s,
        refusalReason,
        creditSource,
        attempts,
        nextAttemptAt,
        retryUntil,
        lastError,
        createdAt,
        answeredAt,
        refundedAt,
        answerSource,
        relativeId,
        relativeLabel,
        relation);
  }

  public QaReading withCreditSource(String source) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        refusalReason,
        source,
        attempts,
        nextAttemptAt,
        retryUntil,
        lastError,
        createdAt,
        answeredAt,
        refundedAt,
        answerSource,
        relativeId,
        relativeLabel,
        relation);
  }

  public QaReading withRefusal(String reason) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        reason,
        creditSource,
        attempts,
        nextAttemptAt,
        retryUntil,
        lastError,
        createdAt,
        answeredAt,
        refundedAt,
        answerSource,
        relativeId,
        relativeLabel,
        relation);
  }

  public QaReading withLastError(String error) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        refusalReason,
        creditSource,
        attempts,
        nextAttemptAt,
        retryUntil,
        error,
        createdAt,
        answeredAt,
        refundedAt,
        answerSource,
        relativeId,
        relativeLabel,
        relation);
  }

  public QaReading withRetry(int tries, Instant next, Instant until, String error) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        QaStatus.RETRYING,
        refusalReason,
        creditSource,
        tries,
        next,
        until,
        error,
        createdAt,
        answeredAt,
        refundedAt,
        answerSource,
        relativeId,
        relativeLabel,
        relation);
  }

  public QaReading withAnsweredAt(Instant at) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        refusalReason,
        creditSource,
        attempts,
        nextAttemptAt,
        retryUntil,
        lastError,
        createdAt,
        at,
        refundedAt,
        answerSource,
        relativeId,
        relativeLabel,
        relation);
  }

  public QaReading withRefundedAt(Instant at) {
    return new QaReading(
        id,
        subjectKind,
        subjectId,
        kind,
        topicKey,
        lang,
        chartHash,
        status,
        refusalReason,
        creditSource,
        attempts,
        nextAttemptAt,
        retryUntil,
        lastError,
        createdAt,
        answeredAt,
        at,
        answerSource,
        relativeId,
        relativeLabel,
        relation);
  }
}
