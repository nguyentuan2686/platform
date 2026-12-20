package dev.platform.reading.tuvi.application.qa;

import java.util.UUID;

/**
 * The relative a reading was read for, as at the time of the question: {@code relation} is the wire
 * code ({@code con_trai}...), {@code label} the name the caller gave. {@code toString} is redacted
 * (the label is a name).
 */
public record AskedRelative(UUID id, String label, String relation) {

  /** Null for the caller's own reading (no relative id). */
  static AskedRelative of(UUID id, String label, String relation) {
    return id == null ? null : new AskedRelative(id, label, relation);
  }

  @Override
  public String toString() {
    return "AskedRelative[id=" + id + ", relation=" + relation + "]";
  }
}
