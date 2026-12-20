package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaStatus;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import java.time.Instant;
import java.util.UUID;

/**
 * One line of the caller's Q&A history. {@code questionPreview}: the start of the first question,
 * for its owner only (never logged), empty when unknown; {@code refused}: declined, no answer;
 * {@code relative}: the relative it was read for, null for the caller's own. {@code toString} is
 * redacted.
 */
public record ReadingSummary(
    UUID readingId,
    QaKind kind,
    QaTopic topic,
    QaStatus status,
    Instant createdAt,
    int followUpsLeft,
    String questionPreview,
    boolean refused,
    AskedRelative relative) {

  public ReadingSummary {
    questionPreview = questionPreview == null ? "" : questionPreview;
  }

  /** Without a preview; refused when the status says so. */
  public ReadingSummary(
      UUID readingId,
      QaKind kind,
      QaTopic topic,
      QaStatus status,
      Instant createdAt,
      int followUpsLeft) {
    this(
        readingId,
        kind,
        topic,
        status,
        createdAt,
        followUpsLeft,
        "",
        status == QaStatus.REFUSED,
        null);
  }

  @Override
  public String toString() {
    return "ReadingSummary[readingId=" + readingId + ", status=" + status + "]";
  }
}
