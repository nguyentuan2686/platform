package dev.platform.reading.core.application.qa;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A reading with its decrypted messages. {@code notice} is the queued, refunded or extractive frame
 * text, or null; for an extractive answer it is the note that the answer was compiled from the
 * knowledge base. {@code answerSource} is null until answered. {@code relativeId}, {@code
 * relativeLabel}, {@code relation}: the relative it was read for, as at the time of the question
 * (all null: the caller's own chart). {@code toString} is redacted.
 */
public record ReadingDetail(
    UUID readingId,
    QaKind kind,
    String topicKey,
    QaStatus status,
    Instant createdAt,
    Instant retryUntil,
    int followUpsLeft,
    String notice,
    String disclaimer,
    List<Message> messages,
    AnswerSource answerSource,
    UUID relativeId,
    String relativeLabel,
    String relation) {

  /** On the caller's own chart. */
  public ReadingDetail(
      UUID readingId,
      QaKind kind,
      String topicKey,
      QaStatus status,
      Instant createdAt,
      Instant retryUntil,
      int followUpsLeft,
      String notice,
      String disclaimer,
      List<Message> messages,
      AnswerSource answerSource) {
    this(
        readingId,
        kind,
        topicKey,
        status,
        createdAt,
        retryUntil,
        followUpsLeft,
        notice,
        disclaimer,
        messages,
        answerSource,
        null,
        null,
        null);
  }

  /**
   * {@code answer} is null while unanswered. {@code topicKey}: the topic the message was read under
   * (a follow-up naming another area moves it); null when unknown.
   */
  public record Message(
      int seq, String question, String answer, Instant createdAt, String topicKey) {

    public Message(int seq, String question, String answer, Instant createdAt) {
      this(seq, question, answer, createdAt, null);
    }

    @Override
    public String toString() {
      return "Message[seq=" + seq + "]";
    }
  }

  @Override
  public String toString() {
    return "ReadingDetail[readingId=" + readingId + ", status=" + status + "]";
  }
}
