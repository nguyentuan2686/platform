package dev.platform.findsvc.domain.profile;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PurposeKind;
import java.time.Instant;
import java.time.Year;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AgePolicyTest {

  private static final Year NOW = Year.of(2026);

  private static FindProfile aged(int age) {
    return FindProfile.create(
        UUID.randomUUID(), Gender.OTHER, NOW.getValue() - age, Instant.EPOCH, NOW);
  }

  @Test
  void seventeen_may_only_post_study_or_activity_purposes() {
    var p = aged(17);

    assertThat(AgePolicy.mayPost(p, PostDomain.ROOMMATE, null, NOW)).isFalse();
    assertThat(AgePolicy.mayPost(p, PostDomain.PURPOSE, PurposeKind.TRAVEL, NOW)).isFalse();
    assertThat(AgePolicy.mayPost(p, PostDomain.PURPOSE, PurposeKind.STUDY, NOW)).isTrue();
    assertThat(AgePolicy.mayPost(p, PostDomain.PURPOSE, PurposeKind.ACTIVITY, NOW)).isTrue();
    assertThat(AgePolicy.mayPost(p, PostDomain.LOST_ITEM, null, NOW)).isFalse();
    assertThat(AgePolicy.mayPost(p, PostDomain.PET, null, NOW)).isFalse();
  }

  @Test
  void sixteen_follows_the_same_rule_as_seventeen() {
    assertThat(AgePolicy.mayPost(aged(16), PostDomain.PURPOSE, PurposeKind.STUDY, NOW)).isTrue();
    assertThat(AgePolicy.mayPost(aged(16), PostDomain.PET, null, NOW)).isFalse();
  }

  @Test
  void eighteen_may_post_everything() {
    var p = aged(18);

    for (PostDomain d : PostDomain.values()) {
      if (d == PostDomain.PURPOSE) {
        for (PurposeKind k : PurposeKind.values()) {
          assertThat(AgePolicy.mayPost(p, d, k, NOW)).isTrue();
        }
      } else {
        assertThat(AgePolicy.mayPost(p, d, null, NOW)).isTrue();
      }
    }
  }
}
