package dev.platform.identity.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * A one-time account recovery code: 20 Crockford base32 characters (100 random bits), shown as four
 * groups of five. Input is normalized (case, dashes and spaces, O=0, I=L=1). Only its SHA-256 is
 * stored (it has enough entropy for a fast hash). {@code toString} redacts.
 */
public record RecoveryCode(String value) {

  static final int LENGTH = 20;
  private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

  public RecoveryCode {
    if (!wellFormed(value)) {
      throw new IllegalArgumentException("not a recovery code");
    }
  }

  private static boolean wellFormed(String v) {
    return v != null && v.length() == LENGTH && v.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0);
  }

  public static RecoveryCode generate(RandomGenerator random) {
    StringBuilder sb = new StringBuilder(LENGTH);
    for (int i = 0; i < LENGTH; i++) {
      sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
    }
    return new RecoveryCode(sb.toString());
  }

  /** The code a user typed, or empty when it cannot be one. */
  public static Optional<RecoveryCode> parse(String typed) {
    if (typed == null || typed.length() > 64) {
      return Optional.empty();
    }
    StringBuilder sb = new StringBuilder(LENGTH);
    for (char c : typed.toUpperCase(Locale.ROOT).toCharArray()) {
      if (c == '-' || Character.isWhitespace(c)) {
        continue;
      }
      sb.append(
          switch (c) {
            case 'O' -> '0';
            case 'I', 'L' -> '1';
            default -> c;
          });
    }
    String v = sb.toString();
    return wellFormed(v) ? Optional.of(new RecoveryCode(v)) : Optional.empty();
  }

  /** {@code XXXXX-XXXXX-XXXXX-XXXXX}. */
  public String display() {
    return value.substring(0, 5)
        + "-"
        + value.substring(5, 10)
        + "-"
        + value.substring(10, 15)
        + "-"
        + value.substring(15);
  }

  public byte[] sha256() {
    return SessionToken.sha256("recovery:" + value);
  }

  @Override
  public String toString() {
    return "RecoveryCode[redacted]";
  }
}
