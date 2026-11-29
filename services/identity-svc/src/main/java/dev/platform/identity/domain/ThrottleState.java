package dev.platform.identity.domain;

import java.time.Instant;

/** A stored throttle row: counted failures, the lock end (or null) and the last update. */
public record ThrottleState(int failures, Instant lockedUntil, Instant updatedAt) {

  public static final ThrottleState NONE = new ThrottleState(0, null, null);
}
