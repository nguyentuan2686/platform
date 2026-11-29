package dev.platform.identity.domain;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What a new password must satisfy: 10-128 characters (the cap bounds the hashing cost), not one
 * repeated character, not containing the username, not on the common-password list (compared
 * lower-cased). Errors name the rule, never the password.
 */
public final class PasswordPolicy {

  public static final int MIN = 10;
  public static final int MAX = 128;

  private final Set<String> common;

  public PasswordPolicy(Set<String> commonPasswords) {
    this.common =
        commonPasswords.stream()
            .map(p -> p.strip().toLowerCase(Locale.ROOT))
            .filter(p -> !p.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
  }

  /** Throws {@link CredentialValidationException} on {@code field} when not acceptable. */
  public void check(String password, Username username, String field) {
    if (password == null || password.length() < MIN) {
      throw new CredentialValidationException(field, "password must be at least 10 characters");
    }
    if (password.length() > MAX) {
      throw new CredentialValidationException(field, "password must be at most 128 characters");
    }
    if (password.chars().distinct().count() == 1) {
      throw new CredentialValidationException(field, "password is too simple");
    }
    String lower = password.toLowerCase(Locale.ROOT);
    if (username != null && lower.contains(username.value())) {
      throw new CredentialValidationException(field, "password must not contain the username");
    }
    if (common.contains(lower)) {
      throw new CredentialValidationException(field, "password is too common");
    }
  }

  /** Whether a presented password could be valid at all (a cheap check before hashing). */
  public static boolean plausible(String password) {
    return password != null && !password.isEmpty() && password.length() <= MAX;
  }
}
