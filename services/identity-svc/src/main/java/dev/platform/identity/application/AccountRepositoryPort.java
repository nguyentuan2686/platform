package dev.platform.identity.application;

import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.LoginProvider;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepositoryPort {

  /** Finds the account for the (verified) email or creates it; {@code created} tells which. */
  Upserted upsert(Email email, Instant now);

  /**
   * Creates an account. {@code email} (verified, may be null) is stored only when no account holds
   * it yet; otherwise the new account has no email. {@code displayName} may be null.
   */
  UUID create(Email email, String displayName, Instant now);

  /** The account's verified email; empty when it has none. */
  Optional<Email> findEmail(UUID accountId);

  Optional<UUID> findByEmail(Email email);

  /** Sets the verified email; false when another account holds it. */
  boolean setEmail(UUID accountId, Email email);

  Optional<UUID> findByIdentity(LoginProvider provider, String subject);

  /**
   * Attaches an external identity. False when the account already has one for the provider or the
   * subject belongs to another account. Throws {@link AccountConflictException} on a concurrent
   * link of the same subject.
   */
  boolean linkIdentity(UUID accountId, LoginProvider provider, String subject, Instant now);

  /** False when the account had no identity of that provider. */
  boolean unlinkIdentity(UUID accountId, LoginProvider provider);

  List<LinkedIdentity> identities(UUID accountId);

  Optional<String> findDisplayName(UUID accountId);

  /** Sets the display name (null clears it). */
  void setDisplayName(UUID accountId, String displayName);

  /** Sets the display name only when the account has none (a provider never overwrites an edit). */
  void setDisplayNameIfAbsent(UUID accountId, String displayName);

  record Upserted(UUID id, boolean created) {}

  record LinkedIdentity(LoginProvider provider, Instant linkedAt) {}
}
