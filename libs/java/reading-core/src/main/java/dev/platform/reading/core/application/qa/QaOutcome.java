package dev.platform.reading.core.application.qa;

import dev.platform.reading.core.domain.qa.RefusalReason;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What the user is told, ending a stream. Texts are server-side frames or the filtered answer. */
public sealed interface QaOutcome {

  /**
   * {@code source} says whether a model or the knowledge base wrote {@code text}; {@code note} is
   * the extractive frame for a knowledge-base answer, else null.
   */
  record Answered(
      UUID readingId,
      int seq,
      String text,
      String disclaimer,
      int followUpsLeft,
      AnswerSource source,
      String note)
      implements QaOutcome {

    /** A model answer. */
    public Answered(UUID readingId, int seq, String text, String disclaimer, int followUpsLeft) {
      this(readingId, seq, text, disclaimer, followUpsLeft, AnswerSource.LLM, null);
    }

    @Override
    public String toString() {
      return "Answered[readingId=" + readingId + ", seq=" + seq + ", source=" + source + "]";
    }
  }

  record Refused(UUID readingId, RefusalReason reason, String text, String disclaimer)
      implements QaOutcome {}

  /** {@code retryUntil} is null when the reading waits for a refund. */
  record Queued(UUID readingId, Instant retryUntil, String text) implements QaOutcome {}

  /**
   * Not answered: the caller must choose whose chart to read first ({@code kind}: {@code
   * need_relative}, {@code choose_relative} or {@code need_family_pass}). {@code relation}: the
   * relation the question named (wire code), or null; {@code options}: the relatives to choose from
   * ({@code choose_relative}); {@code text}: the site's frame. Nothing was stored, charged or
   * counted. {@code toString} is redacted (labels are names).
   */
  record NeedsChoice(String kind, String relation, List<Option> options, String text)
      implements QaOutcome {

    public static final String NEED_RELATIVE = "need_relative";
    public static final String CHOOSE_RELATIVE = "choose_relative";
    public static final String NEED_FAMILY_PASS = "need_family_pass";
    public static final Set<String> KINDS =
        Set.of(NEED_RELATIVE, CHOOSE_RELATIVE, NEED_FAMILY_PASS);

    public NeedsChoice {
      options = options == null ? List.of() : List.copyOf(options);
    }

    /** A relative the caller may pick. {@code toString} is redacted. */
    public record Option(UUID id, String label) {
      @Override
      public String toString() {
        return "Option[id=" + id + "]";
      }
    }

    @Override
    public String toString() {
      return "NeedsChoice[kind=" + kind + ", relation=" + relation + ", options=" + options + "]";
    }
  }

  /**
   * Not answered. {@code LIMIT}: a daily limit or the global cap (come back later); {@code RETRY}:
   * this question could not be answered (model failure or two filter rejects), nothing was counted,
   * ask again.
   */
  record Busy(String text, Reason reason) implements QaOutcome {

    public enum Reason {
      LIMIT,
      RETRY;

      public String wire() {
        return name().toLowerCase(java.util.Locale.ROOT);
      }
    }
  }
}
