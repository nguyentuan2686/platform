package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.QuestionScope;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Result of the synchronous part of a question: either the outcome is already known (replay,
 * refusal, busy) or a {@link Job} must run on the Q&A executor.
 */
public sealed interface Prepared {

  UUID readingId();

  QaKind kind();

  QaTopic topic();

  /** Follow-ups left once this message is answered (0 for free chats). */
  int followUpsLeft();

  record Immediate(UUID readingId, QaKind kind, QaTopic topic, int followUpsLeft, QaOutcome outcome)
      implements Prepared {}

  /**
   * A stored, possibly charged message waiting for the model. {@code cacheKey} is null for
   * follow-ups (never cached). {@code extractive} is the answer compiled from the knowledge base,
   * already filtered, used when no model can answer (null for follow-ups, the retry job, or when it
   * cannot pass the filter); never stored before it is used. {@code scope} decides what a model
   * decline means ({@code AMBIGUOUS}: the model may rule the question out of scope). {@code
   * toString} is redacted: the prompt holds the question.
   */
  record Job(
      UUID readingId,
      QaKind kind,
      QaTopic topic,
      int followUpsLeft,
      int seq,
      Instant createdAt,
      Prompt prompt,
      List<String> usedKeys,
      String cacheKey,
      Extractive extractive,
      QuestionScope.Decision scope)
      implements Prepared {

    /** Without an extractive fallback. */
    public Job(
        UUID readingId,
        QaKind kind,
        QaTopic topic,
        int followUpsLeft,
        int seq,
        Instant createdAt,
        Prompt prompt,
        List<String> usedKeys,
        String cacheKey) {
      this(
          readingId,
          kind,
          topic,
          followUpsLeft,
          seq,
          createdAt,
          prompt,
          usedKeys,
          cacheKey,
          null,
          new QuestionScope.Decision(QuestionScope.Scope.IN_SCOPE, true));
    }

    public boolean followUp() {
      return seq > 0;
    }

    @Override
    public String toString() {
      return "Job[readingId=" + readingId + ", kind=" + kind + ", seq=" + seq + "]";
    }
  }
}
