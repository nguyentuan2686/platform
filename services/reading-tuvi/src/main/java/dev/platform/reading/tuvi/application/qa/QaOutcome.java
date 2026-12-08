package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.domain.qa.RefusalReason;
import java.time.Instant;
import java.util.UUID;

/** What the user is told, ending a stream. Texts are server-side frames or the filtered answer. */
public sealed interface QaOutcome {

  /**
   * {@code source} says whether a model or the knowledge base wrote {@code text}; {@code note} is
   * the extractive frame for a knowledge-base answer, else null.
   */
  record Answered(
      UUID readingId,
      int seq,
      String text,
      String disclaimer,
      int followUpsLeft,
      AnswerSource source,
      String note)
      implements QaOutcome {

    /** A model answer. */
    public Answered(UUID readingId, int seq, String text, String disclaimer, int followUpsLeft) {
      this(readingId, seq, text, disclaimer, followUpsLeft, AnswerSource.LLM, null);
    }

    @Override
    public String toString() {
      return "Answered[readingId=" + readingId + ", seq=" + seq + ", source=" + source + "]";
    }
  }

  record Refused(UUID readingId, RefusalReason reason, String text, String disclaimer)
      implements QaOutcome {}

  /** {@code retryUntil} is null when the reading waits for a refund. */
  record Queued(UUID readingId, Instant retryUntil, String text) implements QaOutcome {}

  /**
   * {@code reason}: {@code limit} (a daily limit, come back later) or {@code retry} (ask again).
   */
  record Busy(String text, String reason) implements QaOutcome {}
}
