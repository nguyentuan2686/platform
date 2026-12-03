package dev.platform.reading.core.application.qa;

import java.util.UUID;

/** A new question. {@code toString} is redacted: it holds the bearer and the question. */
public record AskCommand(
    String bearer, UUID readingId, QaKind kind, String topicKey, String question, String lang) {

  @Override
  public String toString() {
    return "AskCommand[readingId=" + readingId + ", kind=" + kind + ", topic=" + topicKey + "]";
  }
}
