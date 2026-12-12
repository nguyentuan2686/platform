package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.domain.profile.FindProfile;
import dev.platform.findsvc.domain.profile.Gender;
import java.time.Instant;
import java.time.Year;

public record ProfileResponse(
    Gender gender,
    @JsonProperty("birth_year") int birthYear,
    int age,
    @JsonProperty("consent_at") Instant consentAt) {

  static ProfileResponse of(FindProfile profile, Year now) {
    return new ProfileResponse(
        profile.gender(), profile.birthYear(), profile.age(now), profile.consentAt());
  }
}
