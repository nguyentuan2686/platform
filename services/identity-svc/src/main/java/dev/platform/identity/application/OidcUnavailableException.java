package dev.platform.identity.application;

import dev.platform.identity.domain.LoginProvider;

/** A login provider (Google, Facebook) is not configured or could not be reached. */
public class OidcUnavailableException extends RuntimeException {

  private final boolean notConfigured;

  private OidcUnavailableException(String message, boolean notConfigured, Throwable cause) {
    super(message, cause, false, false);
    this.notConfigured = notConfigured;
  }

  public static OidcUnavailableException notConfigured() {
    return notConfigured(LoginProvider.GOOGLE);
  }

  public static OidcUnavailableException notConfigured(LoginProvider provider) {
    return new OidcUnavailableException(name(provider) + " login is not configured", true, null);
  }

  public static OidcUnavailableException unreachable(Throwable cause) {
    return unreachable(LoginProvider.GOOGLE, cause);
  }

  public static OidcUnavailableException unreachable(LoginProvider provider, Throwable cause) {
    return new OidcUnavailableException(name(provider) + " login is unavailable", false, cause);
  }

  private static String name(LoginProvider provider) {
    return provider == LoginProvider.FACEBOOK ? "Facebook" : "Google";
  }

  public boolean isNotConfigured() {
    return notConfigured;
  }
}
