package dev.platform.findsvc.application.port;

import dev.platform.findsvc.domain.profile.FindProfile;
import java.util.Optional;
import java.util.UUID;

public interface ProfileRepository {

  Optional<FindProfile> find(UUID accountId);

  /** Inserts, or updates gender and birth year; the first consent time is kept. */
  void save(FindProfile profile);
}
