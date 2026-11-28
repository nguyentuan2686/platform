package dev.platform.reading.tuvi.application.qa;

import java.util.Locale;

/** Where a stored answer came from (column {@code qa_reading.answer_source}, metric label). */
public enum AnswerSource {
  /** A model answer that passed the filter. */
  LLM,
  /** Compiled from the knowledge base when no model could answer (no charge, no free chat). */
  EXTRACTIVE;

  /** The column and label value: {@code llm} or {@code extractive}. */
  public String wire() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** {@code null} for {@code null} (a reading not answered yet). */
  public static AnswerSource fromWire(String value) {
    return value == null ? null : valueOf(value.toUpperCase(Locale.ROOT));
  }
}
