package dev.platform.identity.domain;

import java.time.Duration;

/**
 * One throttle: from {@code threshold} failures on, the key is locked for {@code base * 2^(n -
 * threshold)}, at most {@code max}; failures are forgotten {@code decay} after the last one. {@code
 * id} is the stored scope name.
 */
public enum ThrottleScope {
  LOGIN_USER("login_user", 5, Duration.ofSeconds(30), Duration.ofHours(1), Duration.ofHours(24)),
  LOGIN_IP("login_ip", 30, Duration.ofSeconds(60), Duration.ofHours(1), Duration.ofHours(1)),
  RECOVER_USER(
      "recover_user", 5, Duration.ofSeconds(30), Duration.ofHours(1), Duration.ofHours(24)),
  RECOVER_IP("recover_ip", 20, Duration.ofSeconds(60), Duration.ofHours(1), Duration.ofHours(1)),
  SIGNUP_IP("signup_ip", 10, Duration.ofHours(1), Duration.ofHours(1), Duration.ofHours(24));

  private final String id;
  private final int threshold;
  private final Duration base;
  private final Duration max;
  private final Duration decay;

  ThrottleScope(String id, int threshold, Duration base, Duration max, Duration decay) {
    this.id = id;
    this.threshold = threshold;
    this.base = base;
    this.max = max;
    this.decay = decay;
  }

  public String id() {
    return id;
  }

  public int threshold() {
    return threshold;
  }

  public Duration base() {
    return base;
  }

  public Duration max() {
    return max;
  }

  public Duration decay() {
    return decay;
  }
}
