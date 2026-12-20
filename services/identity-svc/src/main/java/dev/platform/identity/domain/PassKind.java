package dev.platform.identity.domain;

public enum PassKind {
  MONTH,
  YEAR,
  FAMILY_MONTH,
  FAMILY_YEAR;

  /** A family pass also covers questions about relatives. */
  public boolean family() {
    return this == FAMILY_MONTH || this == FAMILY_YEAR;
  }

  /** Year-length passes are unlimited with the hidden daily cap. */
  public boolean yearly() {
    return this == YEAR || this == FAMILY_YEAR;
  }
}
