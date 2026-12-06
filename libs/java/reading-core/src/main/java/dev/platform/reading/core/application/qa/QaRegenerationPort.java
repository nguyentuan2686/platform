package dev.platform.reading.core.application.qa;

import dev.platform.reading.core.domain.qa.RefusalReason;
import java.util.UUID;

/** Retries generation from a stored prompt while the job holds the reading's claim. */
@FunctionalInterface
public interface QaRegenerationPort {

  Regeneration regenerate(UUID readingId, UUID claim);

  /** What one retry-job attempt did; the retry use case does the status bookkeeping. */
  sealed interface Regeneration {

    /** Answered and stored ({@code RETRYING -> ANSWERED}). */
    record Answered(String provider) implements Regeneration {}

    /** The model declined: the credit is refunded. */
    record Declined(RefusalReason reason, String provider) implements Regeneration {}

    /** The model failed again; {@code code} is the error code. */
    record Failed(String code) implements Regeneration {}

    /** No stored prompt: the question can never be retried, so it is refunded. */
    record NoPrompt() implements Regeneration {}

    /** The reading is gone or no longer {@code RETRYING}: nothing to do. */
    record Settled() implements Regeneration {}
  }
}
