package dev.platform.findsvc.application.port;

import dev.platform.findsvc.domain.Viewer;
import java.util.Optional;

public interface IdentityPort {

  /**
   * The find account behind a bearer token. Empty when the token is not accepted (unauthenticated).
   *
   * @throws AccountRequired when the token is a guest session
   * @throws IdentityUnavailable when identity-svc cannot answer
   */
  Optional<Viewer> resolve(String bearerToken);
}
