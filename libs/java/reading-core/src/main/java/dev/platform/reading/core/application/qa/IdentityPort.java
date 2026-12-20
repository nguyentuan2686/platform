package dev.platform.reading.core.application.qa;

import java.util.UUID;

/** Resolves caller identity and manages reading credits. */
public interface IdentityPort {
  IdentitySubject whoAmI(String bearer);

  ConsumeOutcome consume(UUID accountId, UUID readingId, String topicKey);

  /**
   * As {@link #consume(UUID, UUID, String)}, for a question read on {@code relativeId}'s chart
   * (null: the caller's own). identity-svc spends a family pass only and refuses {@code
   * family_pass_required} without one. Default: the caller's own chart only.
   */
  default ConsumeOutcome consume(UUID accountId, UUID readingId, String topicKey, UUID relativeId) {
    if (relativeId == null) {
      return consume(accountId, readingId, topicKey);
    }
    throw new UnsupportedOperationException("this site does not read relatives");
  }

  RefundOutcome refund(UUID readingId);
}
