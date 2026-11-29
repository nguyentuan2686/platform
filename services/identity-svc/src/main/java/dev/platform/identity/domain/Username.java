package dev.platform.identity.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A login name: 3-30 of {@code [a-z0-9._-]}, starting and ending with a letter or digit, no {@code
 * ..}; case-insensitive (stored lower-cased). Not secret, but never logged: {@code toString}
 * redacts.
 */
public record Username(String value) {

  public static final int MIN = 3;
  public static final int MAX = 30;
  private static final Pattern SHAPE = Pattern.compile("[a-z0-9](?:[a-z0-9._-]*[a-z0-9])?");

  public Username {
    if (value == null) {
      throw invalid();
    }
    value = value.strip().toLowerCase(Locale.ROOT);
    if (value.length() < MIN
        || value.length() > MAX
        || !SHAPE.matcher(value).matches()
        || value.contains("..")) {
      throw invalid();
    }
  }

  private static CredentialValidationException invalid() {
    return new CredentialValidationException(
        "username", "username must be 3-30 of a-z, 0-9, dot, dash or underscore");
  }

  @Override
  public String toString() {
    return "Username[redacted]";
  }
}
