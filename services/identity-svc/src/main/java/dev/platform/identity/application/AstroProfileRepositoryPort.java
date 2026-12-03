package dev.platform.identity.application;

import dev.platform.identity.domain.Subject;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AstroProfileRepositoryPort {

  Optional<Stored> find(Subject owner);

  boolean insert(Subject owner, Stored profile, Instant now);

  void update(Stored profile, Instant now);

  void delete(Subject owner);

  void moveGuestProfile(UUID guestId, UUID accountId);

  record Stored(UUID id, String label, byte[] birthEnc, int keyId, String houseSystem) {
    @Override
    public String toString() {
      return "StoredAstroProfile[redacted]";
    }
  }
}
