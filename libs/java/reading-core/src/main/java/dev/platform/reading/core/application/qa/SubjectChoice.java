package dev.platform.reading.core.application.qa;

import java.util.UUID;

/**
 * Whose chart a question is read on. {@code relativeId}: a relative the caller picked; {@code
 * auto}: the site may detect a relative the question names; {@code asSelf}: the caller asked to be
 * read on their own chart, even when the question names a relative; {@code followUp}: the stored
 * subject of an answered reading (already paid with its first question: the site asks for no pass
 * again). {@link #SELF_AUTO_OFF} is the behaviour before relatives: always the caller's own chart.
 */
public record SubjectChoice(UUID relativeId, boolean auto, boolean asSelf, boolean followUp) {

  public static final SubjectChoice SELF_AUTO_OFF = new SubjectChoice(null, false, false, false);

  /** A new question's choice (never a follow-up). */
  public SubjectChoice(UUID relativeId, boolean auto, boolean asSelf) {
    this(relativeId, auto, asSelf, false);
  }

  /** The stored subject of a reading (a follow-up): that relative, or the caller; no detection. */
  public static SubjectChoice of(UUID relativeId) {
    return relativeId == null ? SELF_AUTO_OFF : new SubjectChoice(relativeId, false, false, true);
  }
}
