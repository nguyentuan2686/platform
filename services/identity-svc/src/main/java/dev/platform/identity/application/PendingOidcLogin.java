package dev.platform.identity.application;

import dev.platform.identity.domain.LoginProvider;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;

/**
 * An authorization in flight: the secrets bound to one {@code state}. {@code linkAccountId} is set
 * when the state was started from the account page to link the provider. Never printed.
 */
public record PendingOidcLogin(
    String state,
    String nonce,
    String codeVerifier,
    URI redirectUri,
    UUID guestId,
    Instant expiresAt,
    LoginProvider provider,
    UUID linkAccountId) {

  public PendingOidcLogin(
      String state,
      String nonce,
      String codeVerifier,
      URI redirectUri,
      UUID guestId,
      Instant expiresAt) {
    this(state, nonce, codeVerifier, redirectUri, guestId, expiresAt, LoginProvider.GOOGLE, null);
  }

  @Override
  public String toString() {
    return "PendingOidcLogin[redacted]";
  }
}
