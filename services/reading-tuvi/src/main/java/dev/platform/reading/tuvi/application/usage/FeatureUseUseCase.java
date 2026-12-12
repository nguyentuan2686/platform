package dev.platform.reading.tuvi.application.usage;

import dev.platform.starter.stats.StatWindow;
import dev.platform.starter.stats.VnDays;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Counts uses of the free tools for the owner's dashboard. Counting never fails the request it
 * belongs to: a storage error is logged at WARN (error class only) and dropped.
 */
public class FeatureUseUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(FeatureUseUseCase.class);

  private final FeatureUsePort port;
  private final Clock clock;

  public FeatureUseUseCase(FeatureUsePort port, Clock clock) {
    this.port = port;
    this.clock = clock;
  }

  /** One use of {@code feature} today (Vietnam day); never throws. */
  public void record(Feature feature) {
    try {
      port.increment(feature, VnDays.today(clock));
    } catch (RuntimeException e) {
      // catch-ok: a lost count must not fail the reading the user asked for; logged at WARN
      LOG.warn(
          "feature use not counted feature={} error={}",
          feature.key(),
          e.getClass().getSimpleName());
    }
  }

  /** The windows of every feature, keyed by {@link Feature}. */
  public Map<Feature, StatWindow> windows() {
    LocalDate today = VnDays.today(clock);
    LocalDate since = today.minusDays(VnDays.HISTORY_DAYS - 1L);
    Map<Feature, StatWindow> out = new EnumMap<>(Feature.class);
    for (Feature f : Feature.values()) {
      out.put(f, port.counts(f, since).window(today));
    }
    return out;
  }
}
