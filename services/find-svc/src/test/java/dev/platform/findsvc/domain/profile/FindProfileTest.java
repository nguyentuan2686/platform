package dev.platform.findsvc.domain.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.Year;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FindProfileTest {

  private static final Year NOW = Year.of(2026);
  private static final UUID ACCOUNT = UUID.randomUUID();
  private static final Instant CONSENT = Instant.parse("2026-12-12T00:00:00Z");

  @Test
  void sixteen_this_year_is_accepted() {
    var profile = FindProfile.create(ACCOUNT, Gender.FEMALE, 2010, CONSENT, NOW);

    assertThat(profile.age(NOW)).isEqualTo(16);
    assertThat(profile.accountId()).isEqualTo(ACCOUNT);
  }

  @Test
  void fifteen_is_under_16() {
    assertThatThrownBy(() -> FindProfile.create(ACCOUNT, Gender.MALE, 2011, CONSENT, NOW))
        .isInstanceOfSatisfying(
            ProfileRejected.class, e -> assertThat(e.reason()).isEqualTo("under_16"));
  }

  @Test
  void birth_year_next_year_is_invalid() {
    assertThatThrownBy(() -> FindProfile.create(ACCOUNT, Gender.OTHER, 2027, CONSENT, NOW))
        .isInstanceOfSatisfying(
            ProfileRejected.class, e -> assertThat(e.reason()).isEqualTo("invalid_birth_year"));
  }

  @Test
  void birth_year_before_1900_is_invalid() {
    assertThatThrownBy(() -> FindProfile.create(ACCOUNT, Gender.OTHER, 1899, CONSENT, NOW))
        .isInstanceOfSatisfying(
            ProfileRejected.class, e -> assertThat(e.reason()).isEqualTo("invalid_birth_year"));
  }
}
