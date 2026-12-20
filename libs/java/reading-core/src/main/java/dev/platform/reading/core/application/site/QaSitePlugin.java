package dev.platform.reading.core.application.site;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.SubjectChoice;
import dev.platform.reading.core.application.qa.SubjectChoiceException;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.GuardResult;
import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.core.domain.qa.Turn;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A reading site's chart, question policy, prompt, and user-facing copy. */
public interface QaSitePlugin<C> {

  boolean supportsLanguage(String lang);

  boolean supportsTopic(String topicKey);

  ZoneId quotaZone();

  /** Local validation may see the original question. This method must not perform I/O. */
  GuardResult guard(String question, String lang);

  /** Local cleanup for the user-visible question in encrypted history. Must not perform I/O. */
  String cleanQuestion(String question);

  String normalizeForCache(String sanitized);

  Scope scope(String sanitized, String lang);

  String intent(String sanitized, String lang);

  /**
   * The topic a first question is answered under: {@code topicKey} (the chip the visitor picked),
   * or another supported topic the scrubbed question clearly names. It is stored with the reading,
   * so the chart facts, prompt, cache, fallback, charge and history all use it. Must not perform
   * I/O. Default: the chip.
   */
  default String answeredTopic(String topicKey, String sanitized, String lang) {
    return topicKey;
  }

  /**
   * Whether a FREE reading takes follow-ups, each one using a free chat of the day. Default: only
   * PAID readings do.
   */
  default boolean freeFollowUps() {
    return false;
  }

  /**
   * The hash of the caller's chart (as {@link Context#chartHash}), so the free-quota view counts
   * the per-chart limit too; empty without a profile or when the chart is not at hand. May perform
   * I/O (profile, chart); never calls a model. Default: empty (the per-subject count only).
   */
  default Optional<String> chartHash(String bearer) {
    return Optional.empty();
  }

  /** The question is already scrubbed. Only chart facts and other site context are returned. */
  Context<C> prepare(String bearer, String topicKey, String sanitized, String lang);

  /**
   * As {@link #prepare(String, String, String, String)}, on the chart {@code choice} names: the
   * returned {@link Context#subject} says whose it is. Throws {@link SubjectChoiceException} when
   * the caller must choose first (then nothing is stored or charged), {@link
   * dev.platform.reading.core.application.qa.SubjectRefusedException} when the question is refused
   * once its subject is known. May perform I/O. Default: the caller's own chart, whatever the
   * choice (a site without relatives).
   */
  default Context<C> prepare(
      String bearer, String topicKey, String sanitized, String lang, SubjectChoice choice) {
    return prepare(bearer, topicKey, sanitized, lang);
  }

  /**
   * The relative {@code relativeId} the caller picked, as stored with a question refused before its
   * chart was read (so the refusal is listed under that relative). May perform I/O; throws {@link
   * dev.platform.reading.core.application.qa.QaNotFoundException} for an id that is not the
   * caller's. Default: the caller's own chart (a site without relatives).
   */
  default Subject subject(String bearer, UUID relativeId) {
    return Subject.SELF;
  }

  /**
   * Builds the prompt and any prefiltered local answer without talking to the model. The pipeline
   * persists the encrypted prompt with the pending reading so the retry job can recover it.
   */
  PromptData prompt(
      Context<C> context,
      String topicKey,
      String sanitized,
      List<Turn> history,
      QaKind kind,
      boolean followUp,
      String lang);

  FilterResult filter(String answer, Prompt prompt, AnswerLimits limits, String lang);

  Optional<Decline> sentinel(String answer, String lang);

  long knowledgeVersion();

  int promptVersion();

  String refusal(RefusalReason reason, String topicKey, String lang);

  String frame(Frame frame, String lang);

  record Scope(String metric, RefusalReason refusal, boolean modelCanRuleOut) {}

  /** {@code subject}: whose chart {@code facts} are ({@link Subject#SELF} when null). */
  record Context<C>(String chartHash, int cacheYear, C facts, Subject subject) {

    public Context {
      subject = subject == null ? Subject.SELF : subject;
    }

    /** The caller's own chart. */
    public Context(String chartHash, int cacheYear, C facts) {
      this(chartHash, cacheYear, facts, Subject.SELF);
    }

    @Override
    public String toString() {
      return "Context[cacheYear=" + cacheYear + ", subject=" + subject + "]";
    }
  }

  /**
   * Whose chart a reading is on: a relative ({@code relativeId}, its {@code relation} wire code and
   * {@code label} as at the time of the question) or the caller ({@link #SELF}, every field null).
   * {@code toString} is redacted (the label is a name).
   */
  record Subject(UUID relativeId, String relation, String label) {

    public static final Subject SELF = new Subject(null, null, null);

    public boolean self() {
      return relativeId == null;
    }

    @Override
    public String toString() {
      return self() ? "Subject[self]" : "Subject[relativeId=" + relativeId + "]";
    }
  }

  record PromptData(Prompt prompt, List<String> usedKeys, Fallback fallback) {
    public PromptData {
      usedKeys = List.copyOf(usedKeys);
    }

    @Override
    public String toString() {
      return "PromptData[usedKeyCount=" + usedKeys.size() + "]";
    }
  }

  record Fallback(String text, AnswerSource source) {
    public Fallback {
      if (source != AnswerSource.EXTRACTIVE && source != AnswerSource.FACTS) {
        throw new IllegalArgumentException("fallback must come from the knowledge base or facts");
      }
    }

    @Override
    public String toString() {
      return "Fallback[source=" + source + "]";
    }
  }

  record Decline(RefusalReason reason, String metric) {}

  /**
   * {@code BUSY}: a daily limit or cap; {@code RETRY}: this question failed, ask again (uncounted).
   */
  enum Frame {
    BUSY,
    RETRY,
    /** A follow-up whose every answer only repeated the thread: it was already answered. */
    REPEAT,
    QUEUED,
    REFUNDED,
    DISCLAIMER,
    FACTS,
    EXTRACTIVE,
    /** The question names a relative the caller has not added ({@code need_relative}). */
    NEED_RELATIVE,
    /** Several relatives have the relation the question names ({@code choose_relative}). */
    CHOOSE_RELATIVE,
    /** Reading a relative's chart needs a family pass ({@code need_family_pass}). */
    NEED_FAMILY_PASS
  }
}
