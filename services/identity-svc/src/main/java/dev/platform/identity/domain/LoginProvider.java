package dev.platform.identity.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** An external identity provider an account can log in with. {@code id} is the stored name. */
public enum LoginProvider {
  GOOGLE("google"),
  FACEBOOK("facebook");

  private final String id;

  LoginProvider(String id) {
    this.id = id;
  }

  public String id() {
    return id;
  }

  /** The provider for a path segment or stored name; empty for anything else. */
  public static Optional<LoginProvider> of(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    String v = raw.strip().toLowerCase(Locale.ROOT);
    return Arrays.stream(values()).filter(p -> p.id.equals(v)).findFirst();
  }
}
