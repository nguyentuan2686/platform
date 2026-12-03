package dev.platform.identity.application;

import dev.platform.identity.domain.AstroBirth;
import dev.platform.identity.domain.AstroProfile;
import dev.platform.identity.domain.Subject;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

public class AstroProfileUseCase {

  private final AstroProfileRepositoryPort profiles;
  private final ProfileRepositoryPort accountLock;
  private final SessionRepositoryPort sessions;
  private final AstroBirthCipherPort cipher;
  private final Clock clock;
  private final TransactionOperations tx;

  public AstroProfileUseCase(
      AstroProfileRepositoryPort profiles,
      ProfileRepositoryPort accountLock,
      SessionRepositoryPort sessions,
      AstroBirthCipherPort cipher,
      Clock clock,
      TransactionOperations tx) {
    this.profiles = profiles;
    this.accountLock = accountLock;
    this.sessions = sessions;
    this.cipher = cipher;
    this.clock = clock;
    this.tx = tx;
  }

  public Optional<View> get(Subject owner) {
    return tx.execute(
        status -> {
          boolean locked = locked(owner);
          return profiles.find(owner).map(row -> new View(open(row), locked));
        });
  }

  public View put(Subject owner, String label, AstroBirth birth, String houseSystem) {
    return tx.execute(
        status -> {
          boolean locked = locked(owner);
          Optional<AstroProfileRepositoryPort.Stored> existing = profiles.find(owner);
          if (existing.isEmpty()) {
            AstroProfile created = new AstroProfile(UUID.randomUUID(), label, birth, houseSystem);
            if (profiles.insert(owner, seal(created), clock.instant())) {
              return new View(created, locked);
            }
            existing = profiles.find(owner);
          }
          AstroProfile updated =
              open(existing.orElseThrow()).update(label, birth, houseSystem, locked);
          profiles.update(seal(updated), clock.instant());
          return new View(updated, locked);
        });
  }

  public void delete(Subject owner) {
    tx.executeWithoutResult(status -> profiles.delete(owner));
  }

  public void mergeGuest(UUID guestId, UUID accountId) {
    tx.executeWithoutResult(
        status -> {
          accountLock.lockAccount(accountId);
          if (profiles.find(new Subject.Account(accountId)).isPresent()) {
            profiles.delete(new Subject.Guest(guestId));
          } else {
            profiles.moveGuestProfile(guestId, accountId);
          }
          sessions.markGuestMerged(guestId, accountId);
        });
  }

  private boolean locked(Subject owner) {
    return owner instanceof Subject.Account a && accountLock.birthLocked(a.id());
  }

  private AstroProfileRepositoryPort.Stored seal(AstroProfile profile) {
    return new AstroProfileRepositoryPort.Stored(
        profile.id(),
        profile.label(),
        cipher.encryptAstro(profile.id(), profile.birth()),
        cipher.currentKeyId(),
        profile.houseSystem());
  }

  private AstroProfile open(AstroProfileRepositoryPort.Stored row) {
    return new AstroProfile(
        row.id(), row.label(), cipher.decryptAstro(row.id(), row.birthEnc()), row.houseSystem());
  }

  public record View(AstroProfile profile, boolean birthLocked) {}
}
