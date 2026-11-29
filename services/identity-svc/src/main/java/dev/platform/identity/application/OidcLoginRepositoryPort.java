package dev.platform.identity.application;

import dev.platform.identity.domain.LoginProvider;
import java.time.Instant;
import java.util.Optional;

public interface OidcLoginRepositoryPort {

  void save(PendingOidcLogin login);

  /** Marks the state used and returns it, only if it is the provider's, unused and not expired. */
  Optional<PendingOidcLogin> consume(LoginProvider provider, String state, Instant now);
}
