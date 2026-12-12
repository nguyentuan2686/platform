package dev.platform.identity.application;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Relatives of an account; every lookup is scoped to the account, so ids never cross accounts. */
public interface RelativeRepositoryPort {

  /** Oldest first. */
  List<StoredRelative> list(UUID accountId);

  /** Empty when the id is unknown or belongs to another account. */
  Optional<StoredRelative> find(UUID accountId, UUID id);

  int count(UUID accountId);

  void insert(UUID accountId, StoredRelative relative, Instant now);

  /** Label, relation, birth and calendar; the lock is not touched. */
  void update(UUID accountId, StoredRelative relative, Instant now);

  void delete(UUID accountId, UUID id);

  /** Sets the birth lock if it is not set yet; the first lock time is kept. */
  void lockBirth(UUID accountId, UUID id, Instant now);
}
