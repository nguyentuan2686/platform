package dev.platform.identity.application;

import dev.platform.identity.domain.LoginProvider;
import java.net.URI;

/** An external login provider (Google OpenID Connect, Facebook OAuth). */
public interface OidcPort {

  /** False when the provider is not configured; login then answers 503. */
  boolean enabled();

  default LoginProvider provider() {
    return LoginProvider.GOOGLE;
  }

  /**
   * Whether the provider's verified email may find an existing account (Google: yes, every stored
   * email is verified, so the mailbox owner is the account owner). Facebook: never (decision 5).
   * Such a provider must also return a matching nonce and a verified email.
   */
  default boolean matchesAccountsByEmail() {
    return true;
  }

  URI authorizationUri(String state, String nonce, String codeChallenge, URI redirectUri);

  /**
   * Exchanges the code and returns the verified claims. Throws {@link UnauthenticatedException}
   * when the provider or the token is not acceptable, {@link OidcUnavailableException} when the
   * provider cannot be reached.
   */
  IdTokenClaims exchange(String code, String codeVerifier, URI redirectUri);
}
