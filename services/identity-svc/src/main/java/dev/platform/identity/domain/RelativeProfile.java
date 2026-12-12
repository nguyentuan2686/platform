package dev.platform.identity.domain;

import java.util.UUID;

/**
 * A relative saved on an account. Label and birth follow the {@link ChartProfile} rules; the gender
 * must agree with the relation. {@code toString} is redacted.
 */
public record RelativeProfile(
    UUID id, Relation relation, String label, BirthData birth, Calendar calendar) {

  public RelativeProfile {
    ChartProfile.requireLabel(label);
    if (id == null || relation == null || birth == null || calendar == null) {
      throw new IllegalArgumentException("incomplete profile");
    }
    relation
        .impliedGender()
        .filter(g -> !g.equals(birth.gender()))
        .ifPresent(
            g -> {
              throw new ProfileValidationException("relation", "relation_gender_mismatch");
            });
  }

  /**
   * The label and calendar are always editable. Once locked, the birth and the relation are not.
   */
  public RelativeProfile update(
      Relation relation, String label, BirthData birth, Calendar calendar, boolean locked) {
    if (locked && !this.birth.equals(birth)) {
      throw new ProfileLockedException();
    }
    if (locked && this.relation != relation) {
      throw new RelativeLockedException();
    }
    return new RelativeProfile(id, relation, label, birth, calendar);
  }

  @Override
  public String toString() {
    return "RelativeProfile[redacted]";
  }
}
