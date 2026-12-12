package dev.platform.identity.application;

import dev.platform.identity.domain.ClientAddress;
import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.LoginThrottlePolicy;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.ThrottleScope;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Applies {@link LoginThrottlePolicy} to keyed throttle rows. Usernames and client addresses are
 * keyed with a server secret before they reach the table. Each failure is recorded in its own short
 * transaction, so a rolled back request still counts.
 */
public final class AuthThrottles {

  private static final int MAX_NAME = 64;

  private final ThrottleRepositoryPort repository;
  private final ClientKeyerPort keyer;
  private final Clock clock;
  private final TransactionOperations tx;

  public AuthThrottles(
      ThrottleRepositoryPort repository,
      ClientKeyerPort keyer,
      Clock clock,
      TransactionOperations tx) {
    this.repository = repository;
    this.keyer = keyer;
    this.clock = clock;
    this.tx = tx;
  }

  /** The key of a typed username (any shape, so unknown and malformed names count too). */
  Optional<ClientKey> userKey(Site site, String typed) {
    if (typed == null) {
      return Optional.empty();
    }
    String name = typed.strip().toLowerCase(Locale.ROOT);
    if (name.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        keyer.key(
            (switch (site) {
                  case TUVI -> "user:";
                  case ASTRO -> "user:astro:";
                  case FIND -> "user:find:";
                })
                + (name.length() > MAX_NAME ? name.substring(0, MAX_NAME) : name)));
  }

  /** The key of the client address; empty when it is not an IP literal. */
  Optional<ClientKey> ipKey(Optional<String> clientIp) {
    return clientIp.flatMap(ClientAddress::normalize).map(a -> keyer.key("ip:" + a));
  }

  /** Throws {@link ThrottledException} while the key is locked. */
  void check(ThrottleScope scope, Optional<ClientKey> key) {
    if (key.isEmpty()) {
      return;
    }
    LoginThrottlePolicy.lockedFor(repository.read(scope, key.get()), clock.instant())
        .ifPresent(
            d -> {
              throw new ThrottledException(d);
            });
  }

  void fail(ThrottleScope scope, Optional<ClientKey> key) {
    key.ifPresent(
        k ->
            tx.executeWithoutResult(
                status ->
                    repository.update(
                        scope,
                        k,
                        s -> LoginThrottlePolicy.afterFailure(scope, s, clock.instant()))));
  }

  void clear(ThrottleScope scope, Optional<ClientKey> key) {
    key.ifPresent(k -> tx.executeWithoutResult(status -> repository.clear(scope, k)));
  }
}
