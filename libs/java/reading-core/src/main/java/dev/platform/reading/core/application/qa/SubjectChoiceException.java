package dev.platform.reading.core.application.qa;

import dev.platform.reading.core.application.qa.QaOutcome.NeedsChoice;
import java.util.List;

/**
 * Thrown by a site's {@code prepare} when the caller must choose whose chart to read before the
 * question can be answered: {@code kind} is {@code need_relative}, {@code choose_relative} or
 * {@code need_family_pass}. The pipeline answers with {@link NeedsChoice}: nothing is stored,
 * charged or counted. The message holds the kind only (never a label).
 */
public class SubjectChoiceException extends RuntimeException {

  private final String kind;
  private final String relation;
  private final List<NeedsChoice.Option> options;

  public SubjectChoiceException(String kind, String relation, List<NeedsChoice.Option> options) {
    super("subject choice needed: " + kind);
    if (!NeedsChoice.KINDS.contains(kind)) {
      throw new IllegalArgumentException("unknown subject choice kind");
    }
    this.kind = kind;
    this.relation = relation;
    this.options = options == null ? List.of() : List.copyOf(options);
  }

  public String kind() {
    return kind;
  }

  public String relation() {
    return relation;
  }

  public List<NeedsChoice.Option> options() {
    return options;
  }
}
