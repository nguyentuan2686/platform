package dev.platform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RelativeProfileTest {

  static final BirthData MALE = new BirthData("1994-03-12T05:30", "Asia/Ho_Chi_Minh", "male");
  static final BirthData FEMALE = new BirthData("1994-03-12T05:30", "Asia/Ho_Chi_Minh", "female");
  static final BirthData OTHER = new BirthData("1994-03-13T05:30", "Asia/Ho_Chi_Minh", "male");

  private static RelativeProfile son() {
    return new RelativeProfile(UUID.randomUUID(), Relation.CON_TRAI, "Bé", MALE, Calendar.VN);
  }

  @Test
  void sonMustBeMale() {
    assertThatThrownBy(
            () ->
                new RelativeProfile(
                    UUID.randomUUID(), Relation.CON_TRAI, "Bé", FEMALE, Calendar.VN))
        .isInstanceOf(ProfileValidationException.class)
        .hasMessage("relation_gender_mismatch");
  }

  @Test
  void daughterMustBeFemale() {
    assertThatThrownBy(
            () -> new RelativeProfile(UUID.randomUUID(), Relation.ME, "Mẹ", MALE, Calendar.VN))
        .isInstanceOf(ProfileValidationException.class)
        .hasMessage("relation_gender_mismatch");
  }

  @Test
  void chauAnyGender() {
    new RelativeProfile(UUID.randomUUID(), Relation.CHAU, "Cháu", MALE, Calendar.VN);
    new RelativeProfile(UUID.randomUUID(), Relation.CHAU, "Cháu", FEMALE, Calendar.VN);
    new RelativeProfile(UUID.randomUUID(), Relation.KHAC, "Bạn", FEMALE, Calendar.VN);
  }

  @Test
  void labelLength() {
    assertThatThrownBy(
            () -> new RelativeProfile(UUID.randomUUID(), Relation.BO, "", MALE, Calendar.VN))
        .isInstanceOf(ProfileValidationException.class);
    assertThatThrownBy(
            () ->
                new RelativeProfile(
                    UUID.randomUUID(), Relation.BO, "x".repeat(41), MALE, Calendar.VN))
        .isInstanceOf(ProfileValidationException.class);
    new RelativeProfile(UUID.randomUUID(), Relation.BO, "x".repeat(40), MALE, Calendar.VN);
  }

  @Test
  void lockedBirthChange() {
    assertThatThrownBy(() -> son().update(Relation.CON_TRAI, "Bé", OTHER, Calendar.VN, true))
        .isInstanceOf(ProfileLockedException.class);
  }

  @Test
  void unlockedChangesAllowed() {
    RelativeProfile updated = son().update(Relation.ANH, "Anh", OTHER, Calendar.CN, false);

    assertThat(updated.relation()).isEqualTo(Relation.ANH);
    assertThat(updated.birth()).isEqualTo(OTHER);
    assertThat(updated.calendar()).isEqualTo(Calendar.CN);
  }

  @Test
  void lockedRelationChange() {
    assertThatThrownBy(() -> son().update(Relation.ANH, "Bé", MALE, Calendar.VN, true))
        .isInstanceOf(RelativeLockedException.class);
  }

  @Test
  void lockedLabelChangeAllowed() {
    RelativeProfile original = son();
    RelativeProfile updated = original.update(Relation.CON_TRAI, "Tí", MALE, Calendar.CN, true);

    assertThat(updated.id()).isEqualTo(original.id());
    assertThat(updated.label()).isEqualTo("Tí");
    assertThat(updated.calendar()).isEqualTo(Calendar.CN);
  }

  @Test
  void updateChecksGenderAgainstRelation() {
    assertThatThrownBy(() -> son().update(Relation.CON_TRAI, "Bé", FEMALE, Calendar.VN, false))
        .isInstanceOf(ProfileValidationException.class)
        .hasMessage("relation_gender_mismatch");
  }

  @Test
  void wireRoundTrip() {
    assertThat(Relation.values()).hasSize(12);
    for (Relation r : Relation.values()) {
      assertThat(r.wire()).isEqualTo(r.name().toLowerCase(java.util.Locale.ROOT));
      assertThat(Relation.fromWire(r.wire())).isEqualTo(r);
    }
    assertThat(Relation.CON_TRAI.wire()).isEqualTo("con_trai");
  }

  @Test
  void impliedGender() {
    assertThat(Relation.CHONG.impliedGender()).isEqualTo(Optional.of("male"));
    assertThat(Relation.VO.impliedGender()).isEqualTo(Optional.of("female"));
    assertThat(Relation.CHAU.impliedGender()).isEmpty();
    assertThat(Relation.KHAC.impliedGender()).isEmpty();
  }

  @Test
  void badWireRejected() {
    assertThatThrownBy(() -> Relation.fromWire("nope"))
        .isInstanceOf(ProfileValidationException.class);
    assertThatThrownBy(() -> Relation.fromWire(null))
        .isInstanceOf(ProfileValidationException.class);
  }

  @Test
  void toStringRedacted() {
    assertThat(son().toString()).isEqualTo("RelativeProfile[redacted]");
  }
}
