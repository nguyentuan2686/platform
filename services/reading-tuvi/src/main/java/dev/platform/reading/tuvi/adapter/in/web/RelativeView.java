package dev.platform.reading.tuvi.adapter.in.web;

import dev.platform.reading.tuvi.application.qa.AskedRelative;

/**
 * {@code relative} of a history row or reading: the person it was read for, as at the time of the
 * question ({@code relation} is the wire code); null for the caller's own. {@code toString} is
 * redacted.
 */
record RelativeView(String label, String relation) {

  static RelativeView of(AskedRelative r) {
    return r == null ? null : new RelativeView(r.label(), r.relation());
  }

  @Override
  public String toString() {
    return "RelativeView[relation=" + relation + "]";
  }
}
