package dev.platform.identity.application;

import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.Site;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Accounts. Every account belongs to one site: an email and an external identity are matched only
 * within that site, so the same address or subject owns one independent account per site.
 */
public interface AccountRepositoryPort {

  /**
   * Finds the site's account for the (verified) email or creates it; {@code created} tells which.
   */
  Upserted upsert(Site site, Email email, Instant now);

  /**
   * Creates an account on the site. {@code email} (verified, may be null) is stored only when no
   * account of the site holds it yet; otherwise the new account has no email. {@code displayName}
   * may be null.
   */
  UUID create(Site site, Email email, String displayName, Instant now);

  /** The site the account belongs to; empty for an unknown account. */
  Optional<Site> siteOf(UUID accountId);

  /** The account's verified email; empty when it has none. */
  Optional<Email> findEmail(UUID accountId);

  Optional<UUID> findByEmail(Site site, Email email);

  /** Sets the verified email; false when another account of the same site holds it. */
  boolean setEmail(UUID accountId, Email email);

  Optional<UUID> findByIdentity(Site site, LoginProvider provider, String subject);

  /**
   * Attaches an external identity (on the account's site). False when the account already has one
   * for the provider or the subject belongs to another account of the site. Throws {@link
   * AccountConflictException} on a concurrent link of the same subject.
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
