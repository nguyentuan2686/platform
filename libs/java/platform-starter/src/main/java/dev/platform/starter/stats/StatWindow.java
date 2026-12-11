package dev.platform.starter.stats;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * An admin KPI over fixed Vietnam-day windows: {@code total} all time (null when the data is not
 * kept for ever, then left out of the JSON), {@code today}, the last 7 and 30 days including today,
 * and the 7 and 30 days before those.
 */
public record StatWindow(
    @JsonInclude(JsonInclude.Include.NON_NULL) Long total,
    long today,
    long d7,
    long d30,
    @JsonProperty("prev_d7") long prevD7,
    @JsonProperty("prev_d30") long prevD30) {}
