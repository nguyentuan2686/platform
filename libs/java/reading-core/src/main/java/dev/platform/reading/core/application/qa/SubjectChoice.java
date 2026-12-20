package dev.platform.reading.core.application.qa;

import java.util.UUID;

/**
 * Whose chart a question is read on. {@code relativeId}: a relative the caller picked; {@code
 * auto}: the site may detect a relative the question names; {@code asSelf}: the caller asked to be
 * read on their own chart, even when the question names a relative. {@link #SELF_AUTO_OFF} is the
 * behaviour before relatives: always the caller's own chart.
 */
public record SubjectChoice(UUID relativeId, boolean auto, boolean asSelf) {

  public static final SubjectChoice SELF_AUTO_OFF = new SubjectChoice(null, false, false);

  /** The stored subject of a reading (a follow-up): that relative, or the caller; no detection. */
  public static SubjectChoice of(UUID relativeId) {
    return relativeId == null ? SELF_AUTO_OFF : new SubjectChoice(relativeId, false, false);
  }
}
