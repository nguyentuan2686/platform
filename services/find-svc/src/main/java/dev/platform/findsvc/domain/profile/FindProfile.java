package dev.platform.findsvc.domain.profile;

import java.time.Instant;
import java.time.Year;
import java.util.Objects;
import java.util.UUID;

public record FindProfile(UUID accountId, Gender gender, int birthYear, Instant consentAt) {

  static final int MIN_BIRTH_YEAR = 1900;
  static final int MIN_AGE = 16;

  public FindProfile {
    Objects.requireNonNull(accountId, "accountId");
    Objects.requireNonNull(gender, "gender");
    Objects.requireNonNull(consentAt, "consentAt");
  }

  /** Validates the birth year against {@code now}; an account under 16 cannot hold a profile. */
  public static FindProfile create(
      UUID accountId, Gender gender, int birthYear, Instant consentAt, Year now) {
    if (birthYear < MIN_BIRTH_YEAR || birthYear > now.getValue()) {
      throw new ProfileRejected(ProfileRejected.INVALID_BIRTH_YEAR);
    }
    if (now.getValue() - birthYear < MIN_AGE) {
      throw new ProfileRejected(ProfileRejected.UNDER_16);
    }
    return new FindProfile(accountId, gender, birthYear, consentAt);
  }

  public int age(Year now) {
    return now.getValue() - birthYear;
  }
}
