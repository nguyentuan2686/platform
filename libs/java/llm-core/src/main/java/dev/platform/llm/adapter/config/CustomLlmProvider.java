package dev.platform.llm.adapter.config;

import dev.platform.llm.application.LlmProviderPort;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * An app's own provider, declared as a bean: when {@code LLM_PROVIDERS} names {@code id}, {@code
 * factory} builds it in place of the built-in provider of that id (e.g. reading-tuvi's offline
 * {@code fake}, which reads its Vietnamese prompts). Built only when listed.
 */
public record CustomLlmProvider(String id, Supplier<LlmProviderPort> factory) {

  public CustomLlmProvider {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(factory, "factory");
  }
}
