package dev.platform.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Exponential lockout over {@link ThrottleScope}s. Pure: the caller reads and stores the {@link
 * ThrottleState}. Unknown usernames are throttled like known ones (the key is an HMAC of the name),
 * so a lockout never tells whether an account exists.
 */
public final class LoginThrottlePolicy {

  private LoginThrottlePolicy() {}

  /** How long the key stays locked, or empty when an attempt may go ahead now. */
  public static Optional<Duration> lockedFor(ThrottleState state, Instant now) {
    if (state.lockedUntil() == null || !state.lockedUntil().isAfter(now)) {
      return Optional.empty();
    }
    return Optional.of(Duration.between(now, state.lockedUntil()));
  }

  /** The state after one more failure (or one more counted event, for sign-ups). */
  public static ThrottleState afterFailure(ThrottleScope scope, ThrottleState state, Instant now) {
    int prior = decayed(scope, state, now) ? 0 : state.failures();
    int failures = prior + 1;
    Instant lockedUntil = null;
    if (failures >= scope.threshold()) {
      int exponent = Math.min(failures - scope.threshold(), 20);
      Duration lock = scope.base().multipliedBy(1L << exponent);
      if (lock.compareTo(scope.max()) > 0) {
        lock = scope.max();
      }
      lockedUntil = now.plus(lock);
    }
    return new ThrottleState(failures, lockedUntil, now);
  }

  private static boolean decayed(ThrottleScope scope, ThrottleState state, Instant now) {
    return state.updatedAt() == null || !state.updatedAt().plus(scope.decay()).isAfter(now);
  }
}
