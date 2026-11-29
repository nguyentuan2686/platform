package dev.platform.identity.domain;

import java.util.Optional;

/**
 * The name shown and used to prefill "Họ tên": trimmed, inner whitespace collapsed, at most 60
 * characters (code points), no control characters. From a provider (Google {@code name}, Facebook
 * {@code name}) or typed by the user. Personal data: never logged.
 */
public final class DisplayName {

  public static final int MAX = 60;

  private DisplayName() {}

  /** A provider's name, cut to fit; empty when blank or unusable. */
  public static Optional<String> fromProvider(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    String clean = collapse(raw.replaceAll("\\p{Cntrl}", " "));
    if (clean.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        clean
            .codePoints()
            .limit(MAX)
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
            .toString());
  }

  /** A name the user typed: empty clears it; too long or with control characters is refused. */
  public static Optional<String> typed(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    if (raw.codePoints().anyMatch(Character::isISOControl)) {
      throw new CredentialValidationException(
          "display_name", "display_name has control characters");
    }
    String clean = collapse(raw);
    if (clean.codePointCount(0, clean.length()) > MAX) {
      throw new CredentialValidationException(
          "display_name", "display_name is at most 60 characters");
    }
    return clean.isEmpty() ? Optional.empty() : Optional.of(clean);
  }

  private static String collapse(String s) {
    return s.strip().replaceAll("\\s+", " ");
  }
}
