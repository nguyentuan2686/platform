package dev.platform.identity.domain;

import java.util.Locale;
import java.util.Optional;

/** How a saved relative relates to the account owner. Some relations imply a gender. */
public enum Relation {
  CON_TRAI("male"),
  CON_GAI("female"),
  VO("female"),
  CHONG("male"),
  BO("male"),
  ME("female"),
  ANH("male"),
  CHI("female"),
  EM_TRAI("male"),
  EM_GAI("female"),
  CHAU(null),
  KHAC(null);

  private final String gender;

  Relation(String gender) {
    this.gender = gender;
  }

  /** Lower-case wire form, for example {@code con_trai}. */
  public String wire() {
    return name().toLowerCase(Locale.ROOT);
  }

  public static Relation fromWire(String value) {
    if (value != null) {
      for (Relation r : values()) {
        if (r.wire().equals(value)) {
          return r;
        }
      }
    }
    throw new ProfileValidationException("relation", "relation is not a known value");
  }

  /** "male" or "female" (the {@link BirthData} gender syntax) when the relation implies one. */
  public Optional<String> impliedGender() {
    return Optional.ofNullable(gender);
  }
}
