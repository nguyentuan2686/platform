package dev.platform.identity.application;

import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Username;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Username/password credentials (table account_credential). */
public interface CredentialRepositoryPort {

  Optional<StoredCredential> findByUsername(Site site, Username username);

  Optional<StoredCredential> findByAccount(UUID accountId);

  /** False when the username is taken or the account already has a credential. */
  boolean insert(
      Site site,
      UUID accountId,
      Username username,
      String passwordHash,
      byte[] recoverySha256,
      Instant now);

  void updatePassword(UUID accountId, String passwordHash, Instant now);

  void updateRecoveryCode(UUID accountId, byte[] recoverySha256, Instant now);

  /** Sets or clears (null) the email waiting for its verification link. */
  void setPendingEmail(UUID accountId, Email email, Instant now);

  /** A credential as stored. Holds a password hash: never printed. */
  record StoredCredential(
      UUID accountId,
      Site site,
      Username username,
      String passwordHash,
      byte[] recoverySha256,
      Email pendingEmail) {

    @Override
    public String toString() {
      return "StoredCredential[redacted]";
    }
  }
}
