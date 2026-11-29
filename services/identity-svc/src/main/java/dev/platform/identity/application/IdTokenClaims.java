package dev.platform.identity.application;

import dev.platform.identity.domain.Email;

/**
 * What a provider asserted about the user: the subject, the email (may be null for Facebook), the
 * nonce (null when the provider has none) and an optional display name. Never printed.
 */
public record IdTokenClaims(
    String subject, Email email, boolean emailVerified, String nonce, String displayName) {

  public IdTokenClaims(String subject, Email email, boolean emailVerified, String nonce) {
    this(subject, email, emailVerified, nonce, null);
  }

  @Override
  public String toString() {
    return "IdTokenClaims[redacted]";
  }
}
