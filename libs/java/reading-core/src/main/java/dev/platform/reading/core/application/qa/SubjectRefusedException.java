package dev.platform.reading.core.application.qa;

import dev.platform.reading.core.domain.qa.RefusalReason;

/**
 * Thrown by a site's {@code prepare} when the question is refused once its subject is known (e.g. a
 * family member's birth data while that relative is not saved): the pipeline refuses it as a scope
 * refusal would (stored as refused, never charged or counted). The message holds the reason only.
 */
public class SubjectRefusedException extends RuntimeException {

  private final RefusalReason reason;

  public SubjectRefusedException(RefusalReason reason) {
    super("subject refused: " + reason);
    this.reason = reason;
  }

  public RefusalReason reason() {
    return reason;
  }
}
