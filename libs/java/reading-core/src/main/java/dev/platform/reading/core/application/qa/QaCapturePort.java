package dev.platform.reading.core.application.qa;

import dev.platform.reading.core.domain.qa.Prompt;
import java.util.UUID;

/**
 * Local evaluation only: records each prompt sent to a model and the raw model output, so a bad
 * answer can be traced to the data sent or to the model. {@link #NONE} everywhere but a local eval
 * stack (see the tuvi {@code QA_EVAL_CAPTURE_DIR} wiring); never enabled in prod.
 */
public interface QaCapturePort {

  /** Records nothing. */
  QaCapturePort NONE = (readingId, seq, prompt, raw, provider) -> {};

  /**
   * {@code raw} is null when the prompt is recorded before any model answered (a fallback answer
   * then shows what data it had). Must never throw.
   */
  void capture(UUID readingId, int seq, Prompt prompt, String raw, String provider);
}
