package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.SubjectChoice;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import java.util.UUID;

/**
 * A new question. {@code choice}: whose chart it is read on ({@link SubjectChoice#SELF_AUTO_OFF}
 * when null: the caller's own, no relative detection). {@code toString} is redacted: it holds the
 * bearer and the question.
 */
public record AskCommand(
    String bearer,
    UUID readingId,
    QaKind kind,
    QaTopic topic,
    String question,
    String lang,
    SubjectChoice choice) {

  public AskCommand {
    choice = choice == null ? SubjectChoice.SELF_AUTO_OFF : choice;
  }

  /** The caller's own chart, no relative detection. */
  public AskCommand(
      String bearer, UUID readingId, QaKind kind, QaTopic topic, String question, String lang) {
    this(bearer, readingId, kind, topic, question, lang, SubjectChoice.SELF_AUTO_OFF);
  }

  @Override
  public String toString() {
    return "AskCommand[readingId=" + readingId + ", kind=" + kind + ", topic=" + topic + "]";
  }
}
