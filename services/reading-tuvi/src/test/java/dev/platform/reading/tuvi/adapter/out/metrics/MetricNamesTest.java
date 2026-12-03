package dev.platform.reading.tuvi.adapter.out.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.adapter.out.llm.OtelLlmMetricsAdapter;
import dev.platform.reading.tuvi.application.qa.AnswerSource;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.MetricData;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Both adapters share one meter in prod ({@code PlatformMeter}): an instrument name used twice
 * mixes two label families in one Prometheus series (the daily report sums {@code qa_answers_total}
 * by provider and result).
 */
class MetricNamesTest {

  private static Set<String> names(Consumer<SdkMeterProvider> record) {
    InMemoryMetricReader reader = InMemoryMetricReader.create();
    SdkMeterProvider provider = SdkMeterProvider.builder().registerMetricReader(reader).build();
    record.accept(provider);
    return reader.collectAllMetrics().stream().map(MetricData::getName).collect(Collectors.toSet());
  }

  @Test
  void qa_and_llm_adapters_register_distinct_instrument_names() {
    Set<String> qa =
        names(
            p -> {
              OtelQaMetrics m = new OtelQaMetrics(p.get("platform"));
              m.answered(AnswerSource.EXTRACTIVE);
              m.intent("marriage");
              m.scope("in_scope");
              m.noMaterial("TinhDuyen");
            });
    Set<String> llm =
        names(
            p -> {
              OtelLlmMetricsAdapter m = new OtelLlmMetricsAdapter(p.get("platform"), Map.of());
              m.call("groq", "ok");
              m.skip("claude", "budget");
              m.tokens("groq", 1, 1, 0);
              m.answer("groq", "answered");
            });

    assertThat(qa).isNotEmpty().doesNotContainAnyElementsOf(llm);
    assertThat(llm).contains("qa.answers");
    assertThat(qa).contains("qa.answer_source");
  }
}
