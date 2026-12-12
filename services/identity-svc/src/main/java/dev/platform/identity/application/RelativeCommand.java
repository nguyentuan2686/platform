package dev.platform.identity.application;

import dev.platform.identity.domain.BirthData;
import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.Relation;

/** What a create or update of a relative asks for. {@code toString} is redacted. */
public record RelativeCommand(Relation relation, String label, BirthData birth, Calendar calendar) {

  @Override
  public String toString() {
    return "RelativeCommand[redacted]";
  }
}
