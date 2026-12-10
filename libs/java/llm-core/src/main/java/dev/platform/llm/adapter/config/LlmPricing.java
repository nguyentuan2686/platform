package dev.platform.llm.adapter.config;

import dev.platform.llm.domain.PaidPricing;
import java.util.Map;

/**
 * Prices and monthly budgets: {@code defaults} ({@code LLM_PAID_*}) for every paid provider not in
 * {@code byId} (claude, openrouter).
 */
public record LlmPricing(PaidPricing defaults, Map<String, PaidPricing> byId) {

  public LlmPricing {
    byId = Map.copyOf(byId);
  }
}
