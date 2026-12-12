package dev.platform.findsvc.domain.post;

import java.util.Locale;

/**
 * A document number and optional holder name in plaintext, alive only between the request and the
 * hasher. Never stored, logged or returned; {@link #toString()} hides both.
 */
public record DocSecret(String number, String holderName) {

  /** Upper-cases and keeps only {@code [0-9A-Z]}, so "001 092-001.234" equals "001092001234". */
  public static String normalizeNumber(String raw) {
    if (raw == null) {
      return "";
    }
    return raw.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "");
  }

  @Override
  public String toString() {
    return "DocSecret[hidden]";
  }

  /** HMAC-SHA256 of the number and, when given, of the holder name (else null). */
  public record DocHashes(byte[] number, byte[] holderName) {
    @Override
    public String toString() {
      return "DocHashes[hidden]";
    }
  }
}
