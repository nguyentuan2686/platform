package dev.platform.identity.adapter.out.oidc;

import dev.platform.identity.application.IdTokenClaims;
import dev.platform.identity.application.OidcPort;
import dev.platform.identity.application.OidcUnavailableException;
import dev.platform.identity.domain.LoginProvider;
import java.net.URI;

/** Stands in when a provider (Google client id, Facebook app id or secret) is not configured. */
public class DisabledOidcAdapter implements OidcPort {

  private final LoginProvider provider;

  public DisabledOidcAdapter() {
    this(LoginProvider.GOOGLE);
  }

  public DisabledOidcAdapter(LoginProvider provider) {
    this.provider = provider;
  }

  @Override
  public boolean enabled() {
    return false;
  }

  @Override
  public LoginProvider provider() {
    return provider;
  }

  @Override
  public boolean matchesAccountsByEmail() {
    return provider == LoginProvider.GOOGLE;
  }

  @Override
  public URI authorizationUri(String state, String nonce, String codeChallenge, URI redirectUri) {
    throw OidcUnavailableException.notConfigured(provider);
  }

  @Override
  public IdTokenClaims exchange(String code, String codeVerifier, URI redirectUri) {
    throw OidcUnavailableException.notConfigured(provider);
  }
}
