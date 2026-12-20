package dev.platform.reading.core.application.qa;

import java.util.UUID;

/**
 * A new question. {@code choice}: whose chart it is read on ({@link SubjectChoice#SELF_AUTO_OFF}
 * when null). {@code toString} is redacted: it holds the bearer and the question.
 */
public record AskCommand(
    String bearer,
    UUID readingId,
    QaKind kind,
    String topicKey,
    String question,
    String lang,
    SubjectChoice choice) {

  public AskCommand {
    choice = choice == null ? SubjectChoice.SELF_AUTO_OFF : choice;
  }

  /** The caller's own chart, no relative detection (the behaviour before relatives). */
  public AskCommand(
      String bearer, UUID readingId, QaKind kind, String topicKey, String question, String lang) {
    this(bearer, readingId, kind, topicKey, question, lang, SubjectChoice.SELF_AUTO_OFF);
  }

  @Override
  public String toString() {
    return "AskCommand[readingId=" + readingId + ", kind=" + kind + ", topic=" + topicKey + "]";
  }
}
