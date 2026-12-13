package dev.platform.reading.core.domain.qa;

/**
 * Why a question is not answered. The site guard yields the first eight; scope checks yield {@link
 * #OFF_TOPIC}, {@link #DAILY_TRIVIA}, {@link #CHITCHAT} and {@link #OTHER_PERSON}; a model sentinel
 * yields {@link #OFF_TOPIC} (for an ambiguous question only) or {@link #INSUFFICIENT} (follow-ups,
 * and when no knowledge-base answer is at hand).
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
  DAILY_TRIVIA,
  /** A greeting, small talk or complaint with no question in it: a nudge to ask, never charged. */
  CHITCHAT,
  /**
   * Another person's chart or birth data ("lá số của vợ tôi", "người sinh năm 1995 hợp tôi không"):
   * a chart is read for its own owner; never charged.
   */
  OTHER_PERSON
}
