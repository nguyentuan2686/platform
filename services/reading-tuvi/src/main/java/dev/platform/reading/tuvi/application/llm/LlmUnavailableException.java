package dev.platform.reading.tuvi.application.llm;

import java.util.Optional;

/**
 * The provider gave no usable answer. {@link #billed()} carries the usage of a reply the provider
 * still charges for (refused, truncated or text-less), so the gateway records its cost; {@link
 * #reason()} says why, for the metrics.
 */
public class LlmUnavailableException extends RuntimeException {

  /** Why the reply was unusable. */
  public enum Reason {
    /** Transport failure, 4xx/5xx, malformed or empty body. */
    ERROR,
    /** The model refused (Anthropic stop_reason refusal). */
    REFUSED,
    /** Cut off at max_tokens (stop_reason max_tokens, finish_reason length). */
    TRUNCATED
  }

  private final transient LlmCompletion billed;
  private final Reason reason;

  public LlmUnavailableException(String message) {
    this(message, (LlmCompletion) null);
  }

  public LlmUnavailableException(String message, Throwable cause) {
    super(message, cause);
    this.billed = null;
    this.reason = Reason.ERROR;
  }

  public LlmUnavailableException(String message, LlmCompletion billed) {
    this(message, billed, Reason.ERROR);
  }

  public LlmUnavailableException(String message, LlmCompletion billed, Reason reason) {
    super(message);
    this.billed = billed;
    this.reason = reason;
  }

  public Optional<LlmCompletion> billed() {
    return Optional.ofNullable(billed);
  }

  public Reason reason() {
    return reason;
  }
}
