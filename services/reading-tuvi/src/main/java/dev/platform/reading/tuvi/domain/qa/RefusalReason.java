package dev.platform.reading.tuvi.domain.qa;

/**
 * Why a question is not answered. The guard yields the first eight; {@link QuestionScope} yields
 * {@link #OFF_TOPIC} and {@link #DAILY_TRIVIA}; a model sentinel yields {@link #OFF_TOPIC} (for an
 * ambiguous question only) or {@link #INSUFFICIENT} (follow-ups, and when no knowledge-base answer
 * is at hand).
 */
public enum RefusalReason {
  MEDICAL,
  LEGAL,
  FINANCE,
  GAMBLING,
  DEATH,
  SELF_HARM,
  INJECTION,
  /** Rites to change one's fate (giải hạn, cúng sao, bùa): Lão Thiên Cơ performs none. */
  RITUAL,
  OFF_TOPIC,
  INSUFFICIENT,
  /** An everyday micro-choice (what to eat or wear): redirected to the daily reading. */
  DAILY_TRIVIA
}
