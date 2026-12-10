package dev.platform.reading.core.application.qa.admin;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.QaStatus;
import java.util.Locale;

/**
 * Where a reading's outcome came from, as the owner reviews it: the stored {@code answer_source}
 * ({@link #LLM}, {@link #EXTRACTIVE}, {@link #FACTS}) when set; else {@link #REFUSED} when it has a
 * refusal reason; else {@link #PENDING} while still owed an answer; else {@link #FAILED}.
 */
public enum AdminSource {
  LLM,
  EXTRACTIVE,
  FACTS,
  REFUSED,
  FAILED,
  PENDING;

  public String wire() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** Null for a value that is not a source (the caller maps it to a 400). */
  public static AdminSource fromWire(String value) {
    for (AdminSource s : values()) {
      if (s.wire().equals(value)) {
        return s;
      }
    }
    return null;
  }

  public static AdminSource of(AnswerSource answer, String refusalReason, QaStatus status) {
    if (answer != null) {
      return valueOf(answer.name());
    }
    if (refusalReason != null) {
      return REFUSED;
    }
    return status == QaStatus.PENDING || status == QaStatus.RETRYING ? PENDING : FAILED;
  }
}
