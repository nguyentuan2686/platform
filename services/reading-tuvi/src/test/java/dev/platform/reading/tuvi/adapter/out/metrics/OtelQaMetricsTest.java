package dev.platform.reading.tuvi.adapter.out.metrics;

import static io.opentelemetry.sdk.testing.assertj.OpenTelemetryAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.tuvi.domain.qa.QuestionIntent;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.LongPointData;
import io.opentelemetry.sdk.metrics.data.MetricData;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import java.util.Collection;
import org.junit.jupiter.api.Test;

class OtelQaMetricsTest {

  final InMemoryMetricReader reader = InMemoryMetricReader.create();
  final SdkMeterProvider provider = SdkMeterProvider.builder().registerMetricReader(reader).build();
  final OtelQaMetrics metrics = new OtelQaMetrics(provider.get("test"));

  long value(Collection<MetricData> all, String metric, Attributes attrs) {
    return all.stream()
        .filter(m -> m.getName().equals(metric))
        .flatMap(m -> m.getLongSumData().getPoints().stream())
        .filter(p -> p.getAttributes().equals(attrs))
        .mapToLong(LongPointData::getValue)
        .sum();
  }

  @Test
  void answers_are_counted_by_source_and_every_source_starts_at_zero() {
    metrics.answered(AnswerSource.EXTRACTIVE);
    metrics.answered(AnswerSource.EXTRACTIVE);

    var all = reader.collectAllMetrics();

    assertThat(value(all, "qa.answer_source", Attributes.of(OtelQaMetrics.SOURCE, "extractive")))
        .isEqualTo(2);
    assertThat(value(all, "qa.answer_source", Attributes.of(OtelQaMetrics.SOURCE, "llm"))).isZero();
    assertThat(all.stream().filter(m -> m.getName().equals("qa.answer_source")).findFirst())
        .hasValueSatisfying(m -> assertThat(m).hasLongSumSatisfying(s -> s.isMonotonic()));
  }

  @Test
  void intents_are_counted_and_unknown_ids_count_as_none() {
    metrics.intent("marriage");
    metrics.intent("not-an-intent");
    metrics.intent(QuestionIntent.NONE);

    var all = reader.collectAllMetrics();

    assertThat(value(all, "qa.intent", Attributes.of(OtelQaMetrics.INTENT, "marriage")))
        .isEqualTo(1);
    assertThat(value(all, "qa.intent", Attributes.of(OtelQaMetrics.INTENT, "none"))).isEqualTo(2);
    assertThat(value(all, "qa.intent", Attributes.of(OtelQaMetrics.INTENT, "children"))).isZero();
    assertThat(value(all, "qa.intent", Attributes.of(OtelQaMetrics.INTENT, "not-an-intent")))
        .isZero();
  }
}
