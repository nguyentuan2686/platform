package dev.platform.llm.adapter.out.provider;

import dev.platform.llm.application.LlmProviderPort;
import dev.platform.llm.domain.LlmCompletion;
import dev.platform.llm.domain.LlmMessage;
import dev.platform.llm.domain.LlmRequest;
import dev.platform.llm.domain.LlmUnavailableException;
import java.util.Locale;

/**
 * The built-in offline {@code fake} provider (the default of {@code LLM_PROVIDERS}): never calls
 * the network. Mode {@code ok} answers with the last user message, {@code fail} is unavailable. An
 * app replaces it with its own fake through {@code CustomLlmProvider}.
 */
public final class EchoLlmProvider implements LlmProviderPort {

  /** What the provider does. */
  public enum Mode {
    OK,
    FAIL
  }

  private final Mode mode;

  public EchoLlmProvider(Mode mode) {
    this.mode = mode;
  }

  /** {@code ok} or {@code fail}, any case; anything else is a configuration error. */
  public static EchoLlmProvider of(String mode) {
    return new EchoLlmProvider(Mode.valueOf(mode.strip().toUpperCase(Locale.ROOT)));
  }

  @Override
  public String id() {
    return "fake";
  }

  @Override
  public boolean paid() {
    return false;
  }

  @Override
  public int dailyRequestLimit() {
    return Integer.MAX_VALUE;
  }

  @Override
  public LlmCompletion complete(LlmRequest request) {
    if (mode == Mode.FAIL) {
      throw new LlmUnavailableException("fake provider in fail mode");
    }
    String text =
        request.messages().stream()
            .filter(m -> m.role() == LlmMessage.Role.USER)
            .reduce((a, b) -> b)
            .map(LlmMessage::content)
            .orElse("");
    int prompt = request.messages().stream().mapToInt(m -> tokens(m.content())).sum();
    return new LlmCompletion(text, id(), prompt, tokens(text));
  }

  private static int tokens(String text) {
    return Math.max(1, text.length() / 4);
  }
}
