package dev.platform.reading.tuvi.application.qa;

/**
 * A filtered answer compiled from the knowledge base. {@code material} is false when no snippet at
 * all resolved: the text then holds the chart facts only (palace stars, year and timing lines),
 * which are always computed, and is used for a free chat only (a paid one waits for a model).
 * {@code toString} is redacted.
 */
public record Extractive(String text, boolean material) {

  @Override
  public String toString() {
    return "Extractive[material=" + material + "]";
  }
}
