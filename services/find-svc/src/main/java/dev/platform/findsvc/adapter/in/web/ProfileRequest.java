package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.domain.profile.Gender;
import jakarta.validation.constraints.NotNull;

public record ProfileRequest(
    @NotNull Gender gender,
    @JsonProperty("birth_year") @NotNull Integer birthYear,
    boolean consent) {}
