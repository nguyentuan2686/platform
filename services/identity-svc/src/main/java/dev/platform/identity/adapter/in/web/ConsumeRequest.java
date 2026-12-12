package dev.platform.identity.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** {@code relative_id} is optional: absent means the question is about the account itself. */
public record ConsumeRequest(
    @JsonProperty("account_id") @NotNull UUID accountId,
    @JsonProperty("reading_id") @NotNull UUID readingId,
    @NotBlank String topic,
    @JsonProperty("relative_id") UUID relativeId) {}
