package dev.platform.identity.application;

import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import java.time.Instant;
import java.util.UUID;

/**
 * A magic link as persisted: only the SHA-256 of the token. It is redeemable only on its {@code
 * site}. {@code guestId} and {@code client} (who asked, for the per-client cap) may be null.
 */
public record PendingMagicLink(
    UUID id,
    Site site,
    Email email,
    byte[] tokenSha256,
    UUID guestId,
    ClientKey client,
    Instant createdAt,
    Instant expiresAt) {

  @Override
  public String toString() {
    return "PendingMagicLink[redacted]";
  }
}
