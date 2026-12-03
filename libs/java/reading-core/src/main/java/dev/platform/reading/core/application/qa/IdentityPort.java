package dev.platform.reading.core.application.qa;

import java.util.UUID;

/** Resolves caller identity and manages reading credits. */
public interface IdentityPort {
  IdentitySubject whoAmI(String bearer);

  ConsumeOutcome consume(UUID accountId, UUID readingId, String topicKey);

  RefundOutcome refund(UUID readingId);
}
