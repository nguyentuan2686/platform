package dev.platform.identity.application;

import java.util.Optional;

/** A bot check (Cloudflare Turnstile) on sign-up, login and recovery. */
public interface HumanCheckPort {

  /** False when no secret is configured: {@link #verify} then accepts anything. */
  boolean enabled();

  /**
   * Throws {@link HumanCheckFailedException} for a missing or rejected token and {@link
   * AuthUnavailableException} when the checker cannot be reached.
   */
  void verify(String token, Optional<String> clientIp);
}
