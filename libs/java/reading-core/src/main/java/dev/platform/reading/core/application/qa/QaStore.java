package dev.platform.reading.core.application.qa;

import dev.platform.reading.core.application.qa.QaRepositoryPort.NewMessage;
import dev.platform.reading.core.application.qa.QaRepositoryPort.StoredMessage;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntFunction;
import org.springframework.transaction.annotation.Transactional;

/**
 * The multi-statement Q&A database steps, each in its own transaction. Never calls another service,
 * so no HTTP call ever runs inside a transaction.
 */
public class QaStore {

  /** Result of inserting a free chat. */
  public enum FreeInsert {
    INSERTED,
    DUPLICATE,
    BUSY,
    /** The subject or chart reached its daily limit of free chats that called a model. */
    MODEL_LIMIT
  }

  /** Result of reserving the next follow-up seq. */
  public sealed interface FollowUpSlot {

    /** The message id was already used on this reading. */
    record Replay(StoredMessage message) implements FollowUpSlot {}

    /** {@code seq} is stored; {@code earlier} are the reading's messages before it. */
    record Reserved(int seq, List<StoredMessage> earlier) implements FollowUpSlot {}

    /** A free follow-up hit the model call limit or the global cap; nothing is stored. */
    record Busy() implements FollowUpSlot {}
  }

  static final int MAX_SEQ = 2;

  private final QaRepositoryPort repo;

  public QaStore(QaRepositoryPort repo) {
    this.repo = repo;
  }

  /** Reading plus first message; false when the id exists (a concurrent duplicate). */
  @Transactional
  public boolean insert(QaReading reading, NewMessage first) {
    return repo.insert(reading, first);
  }

  /**
   * Under an advisory lock on the chart: per-subject and per-chart daily counts (409 {@code
   * free_quota}), then the global cap ({@link FreeInsert#BUSY}), then the insert.
   */
  @Transactional
  public FreeInsert insertFree(
      QaReading reading, NewMessage first, QaSettings settings, Instant since) {
    FreeInsert limits = freeLimits(reading, settings, since);
    if (limits != FreeInsert.INSERTED) {
      return limits;
    }
    if (!repo.insert(reading, first)) {
      return FreeInsert.DUPLICATE;
    }
    repo.markFreeUsed(reading.subjectId(), reading.chartHash(), reading.createdAt());
    return FreeInsert.INSERTED;
  }

  /**
   * Under an advisory lock on the chart: per-subject and per-chart daily counts of free chats (new
   * free questions and free follow-ups alike; 409 {@code free_quota}), then the model call limit
   * and the global cap. {@link FreeInsert#INSERTED} when a free chat may go ahead.
   */
  private FreeInsert freeLimits(QaReading reading, QaSettings settings, Instant since) {
    repo.lockChart(reading.chartHash());
    int limit =
        settings.freeLimit(repo.freeUsedBefore(reading.subjectId(), reading.chartHash(), since));
    if (repo.countFreeBySubject(reading.subjectId(), since) >= limit
        || repo.countFreeByChart(reading.chartHash(), since) >= limit) {
      throw new QaConflictException("free_quota");
    }
    // abuse limit: free chats that called a model, shown as a used chat or not (a refusal, a
    // knowledge-base answer after a decline); the shown counter stays as it is
    int modelLimit = settings.freeModelDailyPerSubject();
    if (repo.countFreeModelBySubject(reading.subjectId(), since) >= modelLimit
        || repo.countFreeModelByChart(reading.chartHash(), since) >= modelLimit) {
      return FreeInsert.MODEL_LIMIT;
    }
    if (repo.countFreeGlobal(since) >= settings.freeGlobalDailyCap()) {
      return FreeInsert.BUSY;
    }
    return FreeInsert.INSERTED;
  }

  private boolean freeChatAllowed(QaReading reading, QaSettings settings, Instant since) {
    return freeLimits(reading, settings, since) == FreeInsert.INSERTED;
  }

  /**
   * Locks the reading ({@code FOR UPDATE}) and stores the next follow-up message, built by {@code
   * message} for its seq.
   */
  @Transactional
  public FollowUpSlot reserveFollowUp(
      UUID readingId,
      UUID subjectId,
      UUID messageId,
      IntFunction<NewMessage> message,
      Instant now) {
    return reserveFollowUp(readingId, subjectId, messageId, message, now, null, null);
  }

  /**
   * As above; with {@code free} limits a FREE reading takes follow-ups too, each one a free chat of
   * the day since {@code since}: under the chart's advisory lock (as {@link #insertFree}) 409
   * {@code free_quota} when the subject or chart used its free chats, {@link FollowUpSlot.Busy} at
   * the model call limit or the global cap.
   */
  @Transactional
  public FollowUpSlot reserveFollowUp(
      UUID readingId,
      UUID subjectId,
      UUID messageId,
      IntFunction<NewMessage> message,
      Instant now,
      QaSettings free,
      Instant since) {
    QaReading reading =
        repo.findForUpdate(readingId)
            .filter(r -> r.subjectId().equals(subjectId))
            .orElseThrow(QaNotFoundException::new);
    Optional<StoredMessage> prior = repo.messageByClientId(messageId);
    if (prior.isPresent()) {
      return new FollowUpSlot.Replay(prior.get());
    }
    boolean freeChat = reading.kind() == QaKind.FREE && free != null;
    if ((reading.kind() != QaKind.PAID && !freeChat) || reading.status() != QaStatus.ANSWERED) {
      throw new QaConflictException("reading_not_answered");
    }
    List<StoredMessage> earlier = repo.messages(readingId);
    // lowest free follow-up seq: a failed (deleted) follow-up frees its seq again
    int seq = 1;
    while (seq <= MAX_SEQ && hasSeq(earlier, seq)) {
      seq++;
    }
    if (seq > MAX_SEQ) {
      throw new QaConflictException("follow_ups_exhausted");
    }
    if (freeChat && !freeChatAllowed(reading, free, since)) {
      return new FollowUpSlot.Busy();
    }
    if (!repo.insertMessage(readingId, message.apply(seq), now)) {
      throw new QaConflictException("reading_conflict");
    }
    return new FollowUpSlot.Reserved(seq, earlier);
  }

  private static boolean hasSeq(List<StoredMessage> messages, int seq) {
    return messages.stream().anyMatch(m -> m.seq() == seq);
  }

  /**
   * Stores an answer; for the first message the reading moves to {@code ANSWERED} first
   * (compare-and-set). False, with nothing written, when the reading or message can no longer be
   * answered (e.g. already answered, refused or waiting for its refund).
   */
  @Transactional
  public boolean answer(
      UUID readingId,
      int seq,
      byte[] answerEnc,
      String provider,
      List<String> usedKeys,
      Instant now) {
    return answer(readingId, seq, answerEnc, provider, usedKeys, now, AnswerSource.LLM);
  }

  /** As above; {@code source} is recorded on the reading with the first answer. */
  @Transactional
  public boolean answer(
      UUID readingId,
      int seq,
      byte[] answerEnc,
      String provider,
      List<String> usedKeys,
      Instant now,
      AnswerSource source) {
    if (seq == 0 && !repo.markAnswered(readingId, now, source)) {
      return false;
    }
    if (!repo.answerMessage(readingId, seq, answerEnc, provider, usedKeys, now)) {
      if (seq == 0) {
        // the reading moved but its message is gone or answered: roll the status back
        throw new IllegalStateException("first message cannot be answered");
      }
      return false;
    }
    return true;
  }

  /**
   * The retry job's answer to a first message: {@code RETRYING -> ANSWERED} only while the job
   * still holds {@code claim}, then the answer. False, with nothing written, otherwise.
   */
  @Transactional
  public boolean answerClaimed(
      UUID readingId, UUID claim, byte[] answerEnc, String provider, Instant now) {
    if (!repo.markAnsweredClaimed(readingId, claim, now)) {
      return false;
    }
    if (!repo.answerMessage(readingId, 0, answerEnc, provider, List.of(), now)) {
      throw new IllegalStateException("first message cannot be answered");
    }
    return true;
  }

  /**
   * Deletes the subject's settled readings. 409 {@code reading_in_progress} when any reading still
   * waits for an answer or refund; the delete itself also skips such readings, so one that becomes
   * in progress concurrently (a paid question being charged) is never deleted.
   */
  @Transactional
  public int deleteAll(UUID subjectId) {
    if (repo.anyInProgress(subjectId)) {
      throw new QaConflictException("reading_in_progress");
    }
    return repo.deleteSettledBySubject(subjectId);
  }
}
