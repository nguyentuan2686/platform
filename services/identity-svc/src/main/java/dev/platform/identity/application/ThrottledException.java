package dev.platform.identity.application;

import java.time.Duration;

/** Too many attempts for this username or client; says the same for unknown usernames. */
public class ThrottledException extends RuntimeException {

  private final Duration retryAfter;

  public ThrottledException(Duration retryAfter) {
    super("too many attempts", null, false, false);
    this.retryAfter = retryAfter;
  }

  /** Whole seconds, at least 1. */
  public long retryAfterSeconds() {
    return Math.max(1, (retryAfter.toMillis() + 999) / 1000);
  }
}
