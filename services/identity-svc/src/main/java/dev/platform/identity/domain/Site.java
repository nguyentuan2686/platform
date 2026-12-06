package dev.platform.identity.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * The product site a guest, account, session or link belongs to. {@code key} is the stored and wire
 * name; tử vi and astrology keep separate accounts, sessions and credits.
 */
public enum Site {
  TUVI("tuvi"),
  ASTRO("astro");

  private final String key;

  Site(String key) {
    this.key = key;
  }

  public String key() {
    return key;
  }

  /** The site for an exact key ({@code tuvi} or {@code astro}); empty for anything else. */
  public static Optional<Site> parse(String raw) {
    if (raw == null) {
      return Optional.empty();
    }
    return Arrays.stream(values()).filter(s -> s.key.equals(raw)).findFirst();
  }
}
