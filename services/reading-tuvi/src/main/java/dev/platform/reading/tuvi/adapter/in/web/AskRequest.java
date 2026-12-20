package dev.platform.reading.tuvi.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.SubjectChoice;
import dev.platform.reading.tuvi.application.qa.AskCommand;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import java.util.UUID;

/**
 * Body of {@code POST /tuvi/qa/readings}. Fields are parsed by hand so a bad value is reported on
 * its own field; {@code lang} and {@code question} are checked by the service. Relatives: {@code
 * relative_id} reads that relative's chart; {@code relative_mode} {@code "auto"} lets the service
 * detect a relative the question names (absent: the caller's own chart, no detection); {@code
 * as_self} reads the caller's own chart even then. {@code toString} is redacted.
 */
public record AskRequest(
    @JsonProperty("reading_id") String readingId,
    String kind,
    String topic,
    String question,
    String lang,
    @JsonProperty("relative_id") String relativeId,
    @JsonProperty("relative_mode") String relativeMode,
    @JsonProperty("as_self") Boolean asSelf) {

  static final String AUTO = "auto";

  AskCommand toCommand(String bearer) {
    UUID id = uuid(readingId, "reading_id");
    QaKind k = parse(QaKind.class, kind, "kind");
    QaTopic t = parse(QaTopic.class, topic, "topic");
    UUID relative = relativeId == null ? null : uuid(relativeId, "relative_id");
    if (relativeMode != null && !AUTO.equals(relativeMode)) {
      throw new QaInvalidRequestException("relative_mode");
    }
    SubjectChoice choice =
        new SubjectChoice(relative, AUTO.equals(relativeMode), Boolean.TRUE.equals(asSelf));
    return new AskCommand(bearer, id, k, t, question, lang, choice);
  }

  static UUID uuid(String value, String field) {
    try {
      return UUID.fromString(value);
    } catch (RuntimeException e) {
      throw new QaInvalidRequestException(field);
    }
  }

  private static <E extends Enum<E>> E parse(Class<E> type, String value, String field) {
    try {
      return Enum.valueOf(type, value);
    } catch (RuntimeException e) {
      throw new QaInvalidRequestException(field);
    }
  }

  @Override
  public String toString() {
    return "AskRequest[redacted]";
  }
}
