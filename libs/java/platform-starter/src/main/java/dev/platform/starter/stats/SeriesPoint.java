package dev.platform.starter.stats;

import java.time.LocalDate;

/** One Vietnam day of a daily series. */
public record SeriesPoint(LocalDate day, long value) {}
