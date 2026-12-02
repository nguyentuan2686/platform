package dev.platform.identity.application;

import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SessionRepositoryPort {

  void createGuest(UUID id, Site site, Instant now);

  void save(StoredSession session);

  /**
   * The subject of an unexpired, unrevoked session with this token hash on this site; a session of
   * the other site is not found.
   */
  Optional<Subject> findActive(byte[] tokenSha256, Site site, Instant now);

  void revoke(byte[] tokenSha256, Instant now);

  void revokeGuestSessions(UUID guestId, Instant now);

  /** Revokes every session of the account except the one with {@code keepSha256} (null: all). */
  void revokeAccountSessions(UUID accountId, byte[] keepSha256, Instant now);

  /** Records that the guest was folded into the account (first merge wins). */
  void markGuestMerged(UUID guestId, UUID accountId);
}
