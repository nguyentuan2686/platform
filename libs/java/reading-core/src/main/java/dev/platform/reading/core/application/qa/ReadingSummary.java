package dev.platform.reading.core.application.qa;

import java.time.Instant;
import java.util.UUID;

/**
 * One line of the caller's Q&A history. {@code questionPreview}: the start of the first question
 * ({@link dev.platform.reading.core.domain.qa.QuestionPreview}), for its owner only, never logged;
 * empty when unknown. {@code refused}: the question was declined (no answer). {@code relativeId},
 * {@code relativeLabel}, {@code relation}: the relative it was read for, as at the time of the
 * question (all null: the caller's own chart). {@code toString} is redacted.
 */
public record ReadingSummary(
    UUID readingId,
    QaKind kind,
    String topicKey,
    QaStatus status,
    Instant createdAt,
    int followUpsLeft,
    String questionPreview,
    boolean refused,
    UUID relativeId,
    String relativeLabel,
    String relation) {

  public ReadingSummary {
    questionPreview = questionPreview == null ? "" : questionPreview;
  }

  /** On the caller's own chart. */
  public ReadingSummary(
      UUID readingId,
      QaKind kind,
      String topicKey,
      QaStatus status,
      Instant createdAt,
      int followUpsLeft,
      String questionPreview,
      boolean refused) {
    this(
        readingId,
        kind,
        topicKey,
        status,
        createdAt,
        followUpsLeft,
        questionPreview,
        refused,
        null,
        null,
        null);
  }

  /** Without a preview; refused when the status says so. */
  public ReadingSummary(
      UUID readingId,
      QaKind kind,
      String topicKey,
      QaStatus status,
      Instant createdAt,
      int followUpsLeft) {
    this(
        readingId,
        kind,
        topicKey,
        status,
        createdAt,
        followUpsLeft,
        "",
        status == QaStatus.REFUSED);
  }

  @Override
  public String toString() {
    return "ReadingSummary[readingId=" + readingId + ", status=" + status + "]";
  }
}
