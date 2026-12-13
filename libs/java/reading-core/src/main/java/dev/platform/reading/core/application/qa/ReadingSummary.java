package dev.platform.reading.core.application.qa;

import java.time.Instant;
import java.util.UUID;

/**
 * One line of the caller's Q&A history. {@code questionPreview}: the start of the first question
 * ({@link dev.platform.reading.core.domain.qa.QuestionPreview}), for its owner only, never logged;
 * empty when unknown. {@code refused}: the question was declined (no answer). {@code toString} is
 * redacted.
 */
public record ReadingSummary(
    UUID readingId,
    QaKind kind,
    String topicKey,
    QaStatus status,
    Instant createdAt,
    int followUpsLeft,
    String questionPreview,
    boolean refused) {

  public ReadingSummary {
    questionPreview = questionPreview == null ? "" : questionPreview;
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
