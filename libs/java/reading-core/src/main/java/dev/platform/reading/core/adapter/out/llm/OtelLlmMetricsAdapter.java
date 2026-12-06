package dev.platform.reading.core.adapter.out.llm;

import dev.platform.reading.core.application.llm.LlmMetricsPort;
import dev.platform.reading.core.application.llm.PaidPricing;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.Meter;
import java.math.BigDecimal;
import java.util.Map;

/**
 * OpenTelemetry counters behind {@link LlmMetricsPort}, read by notify-svc's daily report from
 * Prometheus: {@code llm_calls_total{provider,outcome}}, {@code llm_skips_total{provider,reason}},
 * {@code llm_tokens_total{provider,direction}}, {@code llm_cost_micro_usd_total{provider}}, {@code
 * qa_answers_total{provider,result}} and the gauge {@code llm_budget_micro_usd{provider}} (monthly
 * budget of each priced provider). Attribute values are provider ids and fixed words only.
 */
public final class OtelLlmMetricsAdapter implements LlmMetricsPort {

  private static final AttributeKey<String> PROVIDER = AttributeKey.stringKey("provider");
  private static final AttributeKey<String> OUTCOME = AttributeKey.stringKey("outcome");
  private static final AttributeKey<String> REASON = AttributeKey.stringKey("reason");
  private static final AttributeKey<String> DIRECTION = AttributeKey.stringKey("direction");
  private static final AttributeKey<String> RESULT = AttributeKey.stringKey("result");
  private static final BigDecimal MICRO = BigDecimal.valueOf(1_000_000L);

  private final LongCounter calls;
  private final LongCounter skips;
  private final LongCounter tokens;
  private final LongCounter cost;
  private final LongCounter answers;

  public OtelLlmMetricsAdapter(Meter meter, Map<String, PaidPricing> budgets) {
    calls =
        meter.counterBuilder("llm.calls").setDescription("LLM provider calls by outcome").build();
    skips =
        meter.counterBuilder("llm.skips").setDescription("LLM providers skipped by reason").build();
    tokens = meter.counterBuilder("llm.tokens").setDescription("LLM tokens by direction").build();
    cost =
        meter
            .counterBuilder("llm.cost.micro_usd")
            .setDescription("Paid LLM spend in micro-USD")
            .build();
    answers = meter.counterBuilder("qa.answers").setDescription("Q&A results by provider").build();
    Map<String, PaidPricing> copy = Map.copyOf(budgets);
    meter
        .gaugeBuilder("llm.budget.micro_usd")
        .setDescription("Monthly budget of each priced LLM provider in micro-USD")
        .ofLongs()
        .buildWithCallback(
            m ->
                copy.forEach(
                    (provider, pricing) ->
                        m.record(
                            pricing.monthlyBudgetUsd().multiply(MICRO).longValue(),
                            Attributes.of(PROVIDER, provider))));
  }

  @Override
  public void call(String provider, String outcome) {
    calls.add(1, Attributes.of(PROVIDER, provider, OUTCOME, outcome));
  }

  @Override
  public void skip(String provider, String reason) {
    skips.add(1, Attributes.of(PROVIDER, provider, REASON, reason));
  }

  @Override
  public void tokens(String provider, int input, int output, long costMicroUsd) {
    tokens.add(input, Attributes.of(PROVIDER, provider, DIRECTION, "input"));
    tokens.add(output, Attributes.of(PROVIDER, provider, DIRECTION, "output"));
    if (costMicroUsd > 0) {
      cost.add(costMicroUsd, Attributes.of(PROVIDER, provider));
    }
  }

  @Override
  public void answer(String provider, String result) {
    answers.add(1, Attributes.of(PROVIDER, provider, RESULT, result));
  }
}
