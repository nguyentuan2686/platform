package dev.platform.identity.application;

import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.ThrottleScope;
import dev.platform.identity.domain.ThrottleState;
import java.util.function.UnaryOperator;

/** Throttle rows (table auth_throttle), keyed by an HMAC, never a raw username or address. */
public interface ThrottleRepositoryPort {

  /** The current row, or {@link ThrottleState#NONE}. */
  ThrottleState read(ThrottleScope scope, ClientKey key);

  /** Locks the row (creating it), applies {@code change} and stores the result, atomically. */
  ThrottleState update(ThrottleScope scope, ClientKey key, UnaryOperator<ThrottleState> change);

  void clear(ThrottleScope scope, ClientKey key);
}
