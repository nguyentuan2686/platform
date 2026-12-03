package dev.platform.identity.application;

import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import java.time.Instant;
import java.util.UUID;

/**
 * A session as persisted: only the SHA-256 of the token, never the token. {@code site} is the site
 * of the subject; the session resolves on that site only.
 */
public record StoredSession(
    UUID id, byte[] tokenSha256, Subject subject, Site site, Instant createdAt, Instant expiresAt) {

  @Override
  public String toString() {
    return "StoredSession[redacted]";
  }
}
