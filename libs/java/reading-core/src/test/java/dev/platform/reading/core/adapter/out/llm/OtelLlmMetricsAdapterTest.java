package dev.platform.reading.core.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.application.llm.PaidPricing;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.LongPointData;
import io.opentelemetry.sdk.metrics.data.MetricData;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class OtelLlmMetricsAdapterTest {

  private final InMemoryMetricReader reader = InMemoryMetricReader.create();
  private final SdkMeterProvider provider =
      SdkMeterProvider.builder().registerMetricReader(reader).build();

  /** "attr=value,attr=value" -> value, for one metric. */
  private static Map<String, Long> points(Collection<MetricData> all, String name) {
    Map<String, Long> out = new TreeMap<>();
    for (MetricData m : all) {
      if (!m.getName().equals(name)) {
        continue;
      }
      Collection<LongPointData> pts =
          m.getLongSumData().getPoints().isEmpty()
              ? m.getLongGaugeData().getPoints()
              : m.getLongSumData().getPoints();
      for (LongPointData p : pts) {
        StringBuilder key = new StringBuilder();
        p.getAttributes().asMap().entrySet().stream()
            .sorted(Map.Entry.comparingByKey((a, b) -> a.getKey().compareTo(b.getKey())))
            .forEach(
                e ->
                    key.append(key.isEmpty() ? "" : ",")
                        .append(e.getKey().getKey())
                        .append('=')
                        .append(e.getValue()));
        out.put(key.toString(), p.getValue());
      }
    }
    return out;
  }

  @Test
  void counts_calls_skips_tokens_cost_answers_and_exposes_budgets() {
    var pricing =
        new PaidPricing(new BigDecimal("0.10"), new BigDecimal("0.50"), new BigDecimal("5"));
    var m = new OtelLlmMetricsAdapter(provider.get("test"), Map.of("claude", pricing));

    m.call("groq", "ok");
    m.call("groq", "ok");
    m.call("gemini", "rate_limited");
    m.skip("gemini", "exhausted");
    m.tokens("claude", 100, 20, 1_500);
    m.answer("groq", "khong_du_tu_lieu");

    Collection<MetricData> all = reader.collectAllMetrics();
    assertThat(points(all, "llm.calls"))
        .containsExactlyEntriesOf(
            new TreeMap<>(
                Map.of(
                    "outcome=rate_limited,provider=gemini", 1L, "outcome=ok,provider=groq", 2L)));
    assertThat(points(all, "llm.skips")).containsEntry("provider=gemini,reason=exhausted", 1L);
    assertThat(points(all, "llm.tokens"))
        .containsEntry("direction=input,provider=claude", 100L)
        .containsEntry("direction=output,provider=claude", 20L);
    assertThat(points(all, "llm.cost.micro_usd")).containsEntry("provider=claude", 1_500L);
    assertThat(points(all, "qa.answers"))
        .containsEntry("provider=groq,result=khong_du_tu_lieu", 1L);
    assertThat(points(all, "llm.budget.micro_usd")).containsEntry("provider=claude", 5_000_000L);
    assertThat(AttributeKey.stringKey("provider").getKey()).isEqualTo("provider");
  }

  @Test
  void zero_cost_is_not_recorded_as_a_point() {
    var m = new OtelLlmMetricsAdapter(provider.get("test"), Map.of());
    m.tokens("groq", 10, 5, 0);
    assertThat(points(reader.collectAllMetrics(), "llm.cost.micro_usd")).isEmpty();
  }
}
