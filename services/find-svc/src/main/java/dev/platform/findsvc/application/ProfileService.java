package dev.platform.findsvc.application;

import dev.platform.findsvc.application.port.ProfileRepository;
import dev.platform.findsvc.domain.profile.FindProfile;
import dev.platform.findsvc.domain.profile.Gender;
import dev.platform.findsvc.domain.profile.ProfileRejected;
import java.time.Clock;
import java.time.Year;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

public class ProfileService {

  public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

  private final ProfileRepository repository;
  private final Clock clock;

  public ProfileService(ProfileRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  public Year today() {
    return Year.now(clock.withZone(ZONE));
  }

  public Optional<FindProfile> get(UUID accountId) {
    return repository.find(accountId);
  }

  /** Creates or replaces the profile; consent is mandatory and its first time is kept. */
  public FindProfile put(UUID accountId, Gender gender, int birthYear, boolean consent) {
    if (!consent) {
      throw new ProfileRejected(ProfileRejected.CONSENT_REQUIRED);
    }
    var consentAt =
        repository.find(accountId).map(FindProfile::consentAt).orElseGet(clock::instant);
    var profile = FindProfile.create(accountId, gender, birthYear, consentAt, today());
    repository.save(profile);
    return profile;
  }
}
