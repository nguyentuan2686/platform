package dev.platform.identity.application;

import dev.platform.identity.domain.BirthData;
import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.Relation;
import java.util.UUID;

/** A relative with whether it is locked (asked about once). {@code toString} is redacted. */
public record RelativeView(
    UUID id, Relation relation, String label, BirthData birth, Calendar calendar, boolean locked) {

  @Override
  public String toString() {
    return "RelativeView[redacted]";
  }
}
