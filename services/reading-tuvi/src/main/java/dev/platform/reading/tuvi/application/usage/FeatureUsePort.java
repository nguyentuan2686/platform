package dev.platform.reading.tuvi.application.usage;

import dev.platform.starter.stats.DailyCounts;
import java.time.LocalDate;

/** {@code feature_use_day}: one counter per feature and Vietnam day. */
public interface FeatureUsePort {

  /** Adds one to the counter of {@code feature} on {@code day} (one upsert statement). */
  void increment(Feature feature, LocalDate day);

  /** Per-day counts since {@code since} and the total of one feature. */
  DailyCounts counts(Feature feature, LocalDate since);
}
