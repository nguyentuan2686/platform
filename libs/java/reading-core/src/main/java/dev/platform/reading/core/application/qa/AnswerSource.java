package dev.platform.reading.core.application.qa;

import java.util.Locale;

/** Where a stored answer came from (column {@code qa_reading.answer_source}, metric label). */
public enum AnswerSource {
  /** A model answer that passed the filter. */
  LLM,
  /** Compiled from the knowledge base when no model could answer (no charge, no free chat). */
  EXTRACTIVE,
  /** The chart facts alone: the knowledge base had nothing either (a free chat only). */
  FACTS;

  /** The column and label value: {@code llm}, {@code extractive} or {@code facts}. */
  public String wire() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** {@code null} for {@code null} (a reading not answered yet). */
  public static AnswerSource fromWire(String value) {
    return value == null ? null : valueOf(value.toUpperCase(Locale.ROOT));
  }
}
