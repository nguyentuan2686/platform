package dev.platform.reading.tuvi.application.usage;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.StatWindow;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FeatureUseUseCaseTest {

  /** 2026-12-10 23:30 UTC = 2026-12-11 06:30 in Vietnam. */
  static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T23:30:00Z"), ZoneOffset.UTC);

  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

  static final class FakePort implements FeatureUsePort {
    final List<String> increments = new ArrayList<>();
    boolean broken;
    LocalDate since;

    @Override
    public void increment(Feature feature, LocalDate day) {
      if (broken) {
        throw new IllegalStateException("db down");
      }
      increments.add(feature.key() + "@" + day);
    }

    @Override
    public DailyCounts counts(Feature feature, LocalDate since) {
      this.since = since;
      return feature == Feature.CHART ? new DailyCounts(3, Map.of(TODAY, 2L)) : DailyCounts.empty();
    }
  }

  final FakePort port = new FakePort();
  final FeatureUseUseCase useCase = new FeatureUseUseCase(port, CLOCK);

  @Test
  void a_use_is_counted_on_the_vietnam_day() {
    useCase.record(Feature.NUMBER_CHECK);

    assertThat(port.increments).containsExactly("number_check@2026-12-11");
  }

  @Test
  void a_storage_failure_never_reaches_the_caller() {
    port.broken = true;

    useCase.record(Feature.CHART);

    assertThat(port.increments).isEmpty();
  }

  @Test
  void windows_cover_every_feature() {
    Map<Feature, StatWindow> windows = useCase.windows();

    assertThat(windows).containsOnlyKeys(Feature.values());
    assertThat(windows.get(Feature.CHART)).isEqualTo(new StatWindow(3L, 2, 2, 2, 0, 0));
    assertThat(windows.get(Feature.TODAY).total()).isZero();
    assertThat(port.since).isEqualTo(TODAY.minusDays(59));
  }
}
