package dev.platform.reading.core.application.qa;

import dev.platform.reading.core.domain.qa.RefusalReason;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code qa_reading} and {@code qa_message}. Text columns hold ciphertext only. Multi-statement
 * operations are called inside a {@link QaStore} transaction.
 */
public interface QaRepositoryPort {

  /** A stored message; {@code promptEnc} is kept only until the message is answered or refused. */
  record StoredMessage(
      UUID readingId,
      int seq,
      UUID clientMessageId,
      byte[] questionEnc,
      byte[] answerEnc,
      byte[] promptEnc,
      Instant createdAt,
      Instant answeredAt) {}

  /** A message to insert; {@code promptEnc} may be null. */
  record NewMessage(int seq, UUID clientMessageId, byte[] questionEnc, byte[] promptEnc) {}

  /**
   * A reading with its number of follow-up messages and its encrypted first question (seq 0), for
   * the history preview; {@code firstQuestionEnc} is null when not loaded.
   */
  record Listed(QaReading reading, int followUps, byte[] firstQuestionEnc) {

    public Listed(QaReading reading, int followUps) {
      this(reading, followUps, null);
    }
  }

  /** Inserts the reading and its first message; false when the reading id already exists. */
  boolean insert(QaReading reading, NewMessage first);

  Optional<QaReading> find(UUID id);

  /** {@code SELECT ... FOR UPDATE}: serialises follow-ups of one reading. */
  Optional<QaReading> findForUpdate(UUID id);

  /**
   * Deletes a reading whose consume was refused; only while it is {@code PENDING} and uncharged.
   * Cascades to its messages.
   */
  boolean deleteUncharged(UUID id);

  // Status transitions: each is a compare-and-set on QaStatus.allowedFrom() of its target and
  // returns false (changing nothing) when the reading is gone or in any other status.

  /** Records the credit source on a {@code PENDING} reading. */
  boolean markCharged(UUID id, String creditSource);

  // Every status change also clears the job claim token. The *Claimed variants are the job writes
  // made after an outbound call: they apply only while the caller still holds its claim
  // (claim_token = claim), so a row re-claimed by another replica after the lease ended is never
  // overwritten by the earlier holder.

  /**
   * Status {@code REFUND_PENDING}, due at once; the stored prompt is dropped. Also from an
   * extractive {@code ANSWERED} reading whose refund is not recorded (never from a model answer).
   */
  boolean markRefundPending(UUID id, String lastError);

  /**
   * As {@link #markRefundPending(UUID, String)}, but the first refund attempt waits until {@code
   * notBefore} (null: at once).
   */
  boolean markRefundPending(UUID id, String lastError, Instant notBefore);

  /** {@link #markRefundPending(UUID, String)} by the holder of {@code claim}. */
  boolean markRefundPendingClaimed(UUID id, UUID claim, String lastError);

  /** Status {@code REFUSED} with the reason; the stored prompt is dropped. */
  boolean markRefused(UUID id, RefusalReason reason);

  /**
   * Sets {@code refunded_at} once on a {@code REFUSED} or extractive {@code ANSWERED} reading (its
   * status stays).
   */
  boolean recordRefund(UUID id, Instant at);

  /**
   * identity-svc reports it never charged this {@code REFUSED} or extractive reading (refund 404):
   * clears {@code credit_source} and sets {@code last_error = refund:not_charged}, so the reading
   * is settled (no longer {@link QaReading#owed()}) without claiming a refund happened.
   */
  boolean recordNotCharged(UUID id);

  boolean markRetrying(
      UUID id, int attempts, Instant nextAttemptAt, Instant retryUntil, String lastError);

  /** {@link #markRetrying} by the holder of {@code claim}. */
  boolean markRetryingClaimed(
      UUID id,
      UUID claim,
      int attempts,
      Instant nextAttemptAt,
      Instant retryUntil,
      String lastError);

  /** Status {@code FAILED}; the stored prompt is dropped. */
  boolean markFailed(UUID id, String lastError);

  /** {@link #markFailed} by the holder of {@code claim}. */
  boolean markFailedClaimed(UUID id, UUID claim, String lastError);

  /** Status {@code ANSWERED} with its {@code answer_source}. */
  boolean markAnswered(UUID id, Instant at, AnswerSource source);

  /** {@link #markAnswered} by the holder of {@code claim}. */
  boolean markAnsweredClaimed(UUID id, UUID claim, Instant at);

  /** Stores the answer of one unanswered message and drops its prompt. */
  boolean answerMessage(
      UUID readingId,
      int seq,
      byte[] answerEnc,
      String provider,
      List<String> usedKeys,
      Instant at);

  /** Messages of a reading in {@code seq} order. */
  List<StoredMessage> messages(UUID readingId);

  Optional<StoredMessage> messageByClientId(UUID clientMessageId);

  /** False when the client message id is already used. */
  boolean insertMessage(UUID readingId, NewMessage message, Instant at);

  /** Deletes a follow-up that has no answer yet (an answered one is kept). */
  boolean deleteUnansweredMessage(UUID readingId, int seq);

  /**
   * Free chats used since {@code since}: FREE readings created then that are {@code PENDING} or
   * answered by a model, plus the follow-ups asked then on FREE readings (pending or answered; a
   * failed or declined follow-up is deleted, so never counted).
   */
  int countFreeBySubject(UUID subjectId, Instant since);

  /** As {@link #countFreeBySubject}, per chart. */
  int countFreeByChart(String chartHash, Instant since);

  /**
   * Whether the subject or the chart ({@code null}: the subject only) had a free chat before {@code
   * since}: then today gets the daily free amount, not the first-day one. Kept apart from the
   * readings, so deleting the history or the retention purge never makes a subject new again.
   */
  boolean freeUsedBefore(UUID subjectId, String chartHash, Instant since);

  /** Records that the subject and the chart had a free chat at {@code at} (first time kept). */
  void markFreeUsed(UUID subjectId, String chartHash, Instant at);

  /**
   * FREE chats since {@code since}, for everyone, that are in flight ({@code PENDING}) or called a
   * model (whatever the user was shown): the provider-spend cap. Free follow-ups count each pending
   * one and each recorded model call ({@link #recordFreeFollowUpCall}).
   */
  int countFreeGlobal(Instant since);

  /** As {@link #countFreeGlobal}, per subject: the abuse limit on model calls. */
  int countFreeModelBySubject(UUID subjectId, Instant since);

  /** As {@link #countFreeGlobal}, per chart. */
  int countFreeModelByChart(String chartHash, Instant since);

  /** Records that a model produced a completion for this reading (counted by the caps above). */
  void markModelCalled(UUID id);

  /**
   * Records that a model was called for a follow-up on this FREE reading at {@code at}, with the
   * reading's subject and chart; kept when the follow-up itself is deleted (failed or declined).
   */
  void recordFreeFollowUpCall(UUID readingId, Instant at);

  /** Transaction-scoped advisory lock on the chart hash. */
  void lockChart(String chartHash);

  /** Newest first. */
  List<Listed> listBySubject(UUID subjectId, int limit);

  int countFollowUps(UUID readingId);

  /** The subject's REFUSED readings created at or after {@code since} (a day's refusals). */
  int countRefusedSince(UUID subjectId, Instant since);

  /** Any reading still owed an answer or a refund ({@link QaReading#owed()}). */
  boolean anyInProgress(UUID subjectId);

  /**
   * Deletes the subject's readings except those {@link QaReading#owed()}, in one statement, so a
   * question charged concurrently is never deleted, and in the same statement keeps a tombstone
   * (id, subject, time; no text) of every deleted PAID reading. Returns the number deleted.
   */
  int deleteSettledBySubject(UUID subjectId);

  /**
   * True when {@code id} was a PAID reading deleted from history: identity-svc would accept its
   * consume again without a charge, so the id may never be reused.
   */
  boolean deletedPaid(UUID id);

  /**
   * Moves every reading of the guest to the account (subject kind and id), in one statement that
   * touches nothing else: status, credit source and refund state stay as they are. Returns the
   * number moved; a repeat returns 0.
   */
  int moveGuestReadings(UUID guestId, UUID accountId);

  // Jobs (retry, refund, recovery, retention). Safe with several replicas: a claim is one
  // statement (FOR UPDATE SKIP LOCKED) that takes one row, moves next_attempt_at to leaseUntil and
  // stores the claim token, so the outbound call runs after the commit, no other replica takes the
  // row until the lease ends, and the holder's later writes are fenced on the token.

  /**
   * Claims the {@code RETRYING} reading due at {@code now} that has waited longest: lease end
   * {@code leaseUntil}, claim token {@code claim}.
   */
  Optional<QaReading> claimNextDue(Instant now, Instant leaseUntil, UUID claim);

  /** Claims the oldest {@code REFUND_PENDING} reading not leased or deferred at {@code now}. */
  Optional<QaReading> claimNextRefund(Instant now, Instant leaseUntil, UUID claim);

  /**
   * Charged PAID {@code PENDING} readings created before {@code olderThan} (the process died
   * mid-generation) move to {@code RETRYING}, due at {@code now}, within their retry window.
   * Returns the number moved.
   */
  int requeueStalePending(Instant olderThan, Instant now, Duration retryWindow);

  /**
   * Charged PAID readings refunded after their outcome (a model refusal, an extractive answer),
   * created before {@code olderThan}, whose refund was never recorded (the process died between
   * storing the outcome and the refund call).
   */
  List<UUID> unrefundedRefusals(Instant olderThan, int limit);

  /** Uncharged {@code PENDING} readings created before {@code olderThan} (abandoned). */
  List<QaReading> staleUncharged(Instant olderThan, int limit);

  /**
   * {@code REFUND_PENDING} to {@code REFUNDED} with {@code refunded_at} by the holder of {@code
   * claim}; drops the prompt.
   */
  boolean markRefunded(UUID id, UUID claim, Instant at);

  /**
   * Deletes FREE readings created before {@code before} that are not owed (cascades), and the free
   * follow-up calls recorded before then.
   */
  int purgeFree(Instant before);

  /** Deletes answer-cache entries created before {@code before}. */
  int purgeCache(Instant before);
}
