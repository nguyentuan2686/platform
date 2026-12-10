package dev.platform.identity.application;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Admin questions (table admin_use): one row per reading, never a credit ledger row. Only counts
 * the hidden daily cap and keeps consume and refund idempotent per reading id. Every method joins
 * the caller's transaction.
 */
public interface AdminUsePort {

  Optional<Use> find(UUID readingId);

  /** The account's admin questions created at or after {@code since}. */
  int countSince(UUID accountId, Instant since);

  /** False when the reading id is already recorded (nothing is written). */
  boolean record(UUID accountId, UUID readingId, String topic, Instant at);

  /** Sets the refund time once; later calls keep the first. */
  void markRefunded(UUID readingId, Instant at);

  record Use(UUID accountId, UUID readingId, Instant refundedAt) {}
}
