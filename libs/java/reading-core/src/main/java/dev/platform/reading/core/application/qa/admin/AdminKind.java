package dev.platform.reading.core.application.qa.admin;

import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaReading;
import java.util.Locale;

/** A free chat, a paid question, or a question an admin account asked without being charged. */
public enum AdminKind {
  FREE,
  PAID,
  ADMIN;

  public String wire() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** Null for a value that is not a kind (the caller maps it to a 400). */
  public static AdminKind fromWire(String value) {
    for (AdminKind k : values()) {
      if (k.wire().equals(value)) {
        return k;
      }
    }
    return null;
  }

  public static AdminKind of(QaKind kind, String creditSource) {
    if (QaReading.ADMIN_SOURCE.equals(creditSource)) {
      return ADMIN;
    }
    return kind == QaKind.FREE ? FREE : PAID;
  }
}
