package dev.platform.identity.application;

import dev.platform.identity.domain.RelativeLockedException;
import dev.platform.identity.domain.RelativeProfile;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/**
 * The relatives saved on a tử vi account: at most {@value #MAX_RELATIVES}, birth data sealed with
 * the chart profile cipher. Writes hold the account row lock, so the limit holds under concurrent
 * requests and a delete cannot race the first lock.
 */
public class RelativeUseCase {

  public static final int MAX_RELATIVES = 2;

  private final RelativeRepositoryPort relatives;
  private final ProfileRepositoryPort accountLock;
  private final BirthCipherPort cipher;
  private final Clock clock;
  private final TransactionOperations tx;

  public RelativeUseCase(
      RelativeRepositoryPort relatives,
      ProfileRepositoryPort accountLock,
      BirthCipherPort cipher,
      Clock clock,
      TransactionOperations tx) {
    this.relatives = relatives;
    this.accountLock = accountLock;
    this.cipher = cipher;
    this.clock = clock;
    this.tx = tx;
  }

  public List<RelativeView> list(UUID accountId) {
    return tx.execute(status -> relatives.list(accountId).stream().map(this::open).toList());
  }

  /** Throws {@link ProfileNotFoundException} when the id is not one of the account's relatives. */
  public RelativeView get(UUID accountId, UUID id) {
    return tx.execute(status -> open(require(accountId, id)));
  }

  /** Throws {@link RelativesFullException} when the account already has the maximum. */
  public RelativeView create(UUID accountId, RelativeCommand command) {
    RelativeProfile profile =
        new RelativeProfile(
            UUID.randomUUID(),
            command.relation(),
            command.label(),
            command.birth(),
            command.calendar());
    return tx.execute(
        status -> {
          accountLock.lockAccount(accountId);
          if (relatives.count(accountId) >= MAX_RELATIVES) {
            throw new RelativesFullException();
          }
          relatives.insert(accountId, seal(profile, false), clock.instant());
          return view(profile, false);
        });
  }

  /** Once locked, only the label and calendar may change. */
  public RelativeView update(UUID accountId, UUID id, RelativeCommand command) {
    return tx.execute(
        status -> {
          accountLock.lockAccount(accountId);
          StoredRelative stored = require(accountId, id);
          RelativeProfile updated =
              profile(stored)
                  .update(
                      command.relation(),
                      command.label(),
                      command.birth(),
                      command.calendar(),
                      stored.locked());
          relatives.update(accountId, seal(updated, stored.locked()), clock.instant());
          return view(updated, stored.locked());
        });
  }

  /** A locked relative cannot be deleted ({@link RelativeLockedException}). */
  public void delete(UUID accountId, UUID id) {
    tx.executeWithoutResult(
        status -> {
          accountLock.lockAccount(accountId);
          if (require(accountId, id).locked()) {
            throw new RelativeLockedException();
          }
          relatives.delete(accountId, id);
        });
  }

  /** Locks the relative's birth and relation at the first charged question about it. */
  public void lockBirth(UUID accountId, UUID id, Instant now) {
    tx.executeWithoutResult(
        status -> {
          accountLock.lockAccount(accountId); // a concurrent delete waits, then sees the lock
          require(accountId, id);
          relatives.lockBirth(accountId, id, now);
        });
  }

  public boolean owns(UUID accountId, UUID id) {
    return Boolean.TRUE.equals(tx.execute(status -> relatives.find(accountId, id).isPresent()));
  }

  private StoredRelative require(UUID accountId, UUID id) {
    return relatives.find(accountId, id).orElseThrow(ProfileNotFoundException::new);
  }

  private StoredRelative seal(RelativeProfile profile, boolean locked) {
    return new StoredRelative(
        profile.id(),
        profile.relation(),
        profile.label(),
        cipher.encrypt(profile.id(), profile.birth()),
        cipher.currentKeyId(),
        profile.calendar(),
        locked);
  }

  private RelativeProfile profile(StoredRelative stored) {
    return new RelativeProfile(
        stored.id(),
        stored.relation(),
        stored.label(),
        cipher.decrypt(stored.id(), stored.birthEnc()),
        stored.calendar());
  }

  private RelativeView open(StoredRelative stored) {
    return view(profile(stored), stored.locked());
  }

  private static RelativeView view(RelativeProfile p, boolean locked) {
    return new RelativeView(p.id(), p.relation(), p.label(), p.birth(), p.calendar(), locked);
  }
}
