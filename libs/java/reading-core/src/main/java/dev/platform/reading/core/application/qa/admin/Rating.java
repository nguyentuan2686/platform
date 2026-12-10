package dev.platform.reading.core.application.qa.admin;

import java.util.Locale;

/** The owner's verdict on an answer (column {@code qa_review.rating}). */
public enum Rating {
  GOOD,
  BAD;

  public String wire() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** Null for anything else, including null. */
  public static Rating fromWire(String value) {
    for (Rating r : values()) {
      if (r.wire().equals(value)) {
        return r;
      }
    }
    return null;
  }
}
