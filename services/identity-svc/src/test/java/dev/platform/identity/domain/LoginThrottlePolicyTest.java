package dev.platform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LoginThrottlePolicyTest {

  static final Instant T0 = Instant.parse("2026-11-29T10:00:00Z");

  @Test
  void below_the_threshold_nothing_is_locked() {
    ThrottleState s = ThrottleState.NONE;
    for (int i = 0; i < 4; i++) {
      s = LoginThrottlePolicy.afterFailure(ThrottleScope.LOGIN_USER, s, T0);
    }
    assertThat(s.failures()).isEqualTo(4);
    assertThat(s.lockedUntil()).isNull();
    assertThat(LoginThrottlePolicy.lockedFor(s, T0)).isEmpty();
  }

  @Test
  void the_lock_doubles_from_the_threshold_and_is_capped() {
    ThrottleState s = new ThrottleState(4, null, T0);

    s = LoginThrottlePolicy.afterFailure(ThrottleScope.LOGIN_USER, s, T0);
    assertThat(LoginThrottlePolicy.lockedFor(s, T0)).contains(Duration.ofSeconds(30));
    s = LoginThrottlePolicy.afterFailure(ThrottleScope.LOGIN_USER, s, T0);
    assertThat(LoginThrottlePolicy.lockedFor(s, T0)).contains(Duration.ofSeconds(60));
    s = LoginThrottlePolicy.afterFailure(ThrottleScope.LOGIN_USER, s, T0);
    assertThat(LoginThrottlePolicy.lockedFor(s, T0)).contains(Duration.ofSeconds(120));

    ThrottleState many = new ThrottleState(200, null, T0);
    ThrottleState capped = LoginThrottlePolicy.afterFailure(ThrottleScope.LOGIN_USER, many, T0);
    assertThat(LoginThrottlePolicy.lockedFor(capped, T0)).contains(Duration.ofHours(1));
  }

  @Test
  void a_lock_ends_and_failures_decay() {
    ThrottleState locked = new ThrottleState(5, T0.plusSeconds(30), T0);
    assertThat(LoginThrottlePolicy.lockedFor(locked, T0.plusSeconds(30))).isEmpty();

    ThrottleState later =
        LoginThrottlePolicy.afterFailure(
            ThrottleScope.LOGIN_USER, locked, T0.plus(Duration.ofHours(24)));
    assertThat(later.failures()).isEqualTo(1);
    assertThat(later.lockedUntil()).isNull();
    assertThat(later.updatedAt()).isEqualTo(T0.plus(Duration.ofHours(24)));
  }

  @Test
  void every_scope_has_sane_limits() {
    for (ThrottleScope scope : ThrottleScope.values()) {
      assertThat(scope.id()).matches("[a-z_]+");
      assertThat(scope.threshold()).isPositive();
      assertThat(scope.base()).isPositive();
      assertThat(scope.max()).isGreaterThanOrEqualTo(scope.base());
      assertThat(scope.decay()).isPositive();
    }
  }
}
