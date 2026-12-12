package dev.platform.llm.adapter.config;

import dev.platform.llm.application.LlmProviderPort;
import java.util.List;

/** The enabled providers in failover order ({@code LLM_PROVIDERS} minus those without a key). */
public record LlmProviders(List<LlmProviderPort> ordered) {

  public LlmProviders {
    ordered = List.copyOf(ordered);
  }
}
