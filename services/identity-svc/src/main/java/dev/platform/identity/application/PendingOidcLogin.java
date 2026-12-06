package dev.platform.identity.application;

import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.Site;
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
    Site site,
    UUID linkAccountId) {

  @Override
  public String toString() {
    return "PendingOidcLogin[redacted]";
  }
}
