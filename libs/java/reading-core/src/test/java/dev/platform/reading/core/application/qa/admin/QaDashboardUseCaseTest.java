package dev.platform.reading.core.application.qa.admin;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.application.qa.admin.QaDashboard.ProviderUsage;
import dev.platform.reading.core.application.qa.admin.QaDashboard.RecentReading;
import dev.platform.reading.core.application.qa.admin.QaDashboard.TopicCount;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.StatWindow;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QaDashboardUseCaseTest {

  /** 2026-12-11 08:00 in Vietnam. */
  static final Instant NOW = Instant.parse("2026-12-11T01:00:00Z");

  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

  final FakePort port = new FakePort();
  final QaDashboardUseCase useCase = new QaDashboardUseCase(port, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void an_empty_store_gives_zeros_every_kind_and_thirty_point_series() {
    QaDashboard d = useCase.dashboard("acc-1");

    assertThat(d.questions()).isEqualTo(new StatWindow(0L, 0, 0, 0, 0, 0));
    assertThat(d.byKindD30())
        .containsExactly(Map.entry("paid", 0L), Map.entry("free", 0L), Map.entry("admin", 0L));
    assertThat(d.unanswered()).isEqualTo(new QaDashboard.Unanswered(0, 0, 0, 0, 0));
    assertThat(d.latencyD7()).isEqualTo(new QaDashboard.Latency(0, 0));
    assertThat(d.series().questions()).hasSize(30);
    assertThat(d.series().answered()).hasSize(30);
    assertThat(d.series().unanswered()).hasSize(30);
    assertThat(d.series().llmCostMicroUsd()).hasSize(30);
    assertThat(d.recent()).isEmpty();
  }

  @Test
  void windows_statuses_and_cutoffs_use_vietnam_days() {
    port.counts = Map.of(QaDashboardPort.Metric.QUESTIONS, new DailyCounts(9, Map.of(TODAY, 4L)));
    port.cost = new DailyCounts(500, Map.of(TODAY, 200L));
    port.status = Map.of("PENDING", 1L, "RETRYING", 2L, "FAILED", 3L, "REFUND_PENDING", 4L);
    port.kinds = Map.of("free", 7L);

    QaDashboard d = useCase.dashboard("acc-1");

    assertThat(d.questions()).isEqualTo(new StatWindow(9L, 4, 4, 4, 0, 0));
    assertThat(d.llm().costMicroUsd().today()).isEqualTo(200);
    assertThat(d.series().llmCostMicroUsd().getLast().value()).isEqualTo(200);
    assertThat(d.unanswered()).isEqualTo(new QaDashboard.Unanswered(1, 2, 3, 4, 5));
    assertThat(d.byKindD30().get("free")).isEqualTo(7);
    assertThat(d.latencyD7()).isEqualTo(new QaDashboard.Latency(1200, 3000));
    assertThat(d.byTopicD30()).containsExactly(new TopicCount("TaiLoc", 2));
    assertThat(d.llm().byProviderD30()).hasSize(1);
    assertThat(d.recent()).hasSize(1);
    // 00:00 VN of 2026-12-11 minus 59 days; the 30- and 7-day windows start at VN midnight too
    assertThat(port.since).isEqualTo(Instant.parse("2026-10-12T17:00:00Z"));
    assertThat(port.d30).isEqualTo(Instant.parse("2026-11-11T17:00:00Z"));
    assertThat(port.d7).isEqualTo(Instant.parse("2026-12-04T17:00:00Z"));
    assertThat(port.llmSince).isEqualTo(TODAY.minusDays(59));
    assertThat(port.providerSince).isEqualTo(TODAY.minusDays(29));
    assertThat(port.recentLimit).isEqualTo(10);
  }

  static final class FakePort implements QaDashboardPort {
    Map<Metric, DailyCounts> counts = Map.of();
    DailyCounts cost = DailyCounts.empty();
    Map<String, Long> status = Map.of();
    Map<String, Long> kinds = Map.of();
    Instant since;
    Instant d30;
    Instant d7;
    LocalDate llmSince;
    LocalDate providerSince;
    int recentLimit;
    final List<RecentReading> recent = new ArrayList<>();

    @Override
    public DailyCounts daily(Metric metric, Instant since) {
      this.since = since;
      return counts.getOrDefault(metric, DailyCounts.empty());
    }

    @Override
    public DailyCounts llmDaily(LlmMetric metric, LocalDate since) {
      llmSince = since;
      return metric == LlmMetric.COST_MICRO_USD ? cost : DailyCounts.empty();
    }

    @Override
    public Map<String, Long> byStatus() {
      return status;
    }

    @Override
    public long refusedSince(Instant since) {
      return status.isEmpty() ? 0 : 5;
    }

    @Override
    public Map<String, Long> byKindSince(Instant since) {
      d30 = since;
      return kinds;
    }

    @Override
    public List<TopicCount> byTopicSince(Instant since) {
      return status.isEmpty() ? List.of() : List.of(new TopicCount("TaiLoc", 2));
    }

    @Override
    public long[] latencySince(Instant since) {
      d7 = since;
      return status.isEmpty() ? new long[2] : new long[] {1200, 3000};
    }

    @Override
    public List<ProviderUsage> llmByProviderSince(LocalDate since) {
      providerSince = since;
      return status.isEmpty()
          ? List.of()
          : List.of(new ProviderUsage("cerebras", 3, 100, 50, 0, null));
    }

    @Override
    public List<RecentReading> recent(int limit) {
      recentLimit = limit;
      return status.isEmpty()
          ? recent
          : List.of(new RecentReading(UUID.randomUUID(), "free", "TaiLoc", "PENDING", NOW, null));
    }
  }
}
