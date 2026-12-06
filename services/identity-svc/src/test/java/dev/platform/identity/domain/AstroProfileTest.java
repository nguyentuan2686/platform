package dev.platform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class AstroProfileTest {

  private static final String TIME = "1994-03-12T05:30";
  private static final String ZONE = "Asia/Ho_Chi_Minh";
  private static final AstroBirth BIRTH = new AstroBirth(TIME, ZONE, 10.77, 106.7, "Sài Gòn", true);

  @Test
  void incomplete_or_invalid_birth_fields_are_reported_by_name() {
    invalid("birth.birth", () -> new AstroBirth("1994-02-30T05:30", ZONE, 0.0, 0.0, "City", true));
    invalid("birth.birth", () -> new AstroBirth("1899-02-20T05:30", ZONE, 0.0, 0.0, "City", true));
    invalid("birth.zone", () -> new AstroBirth(TIME, "+07:00", 0.0, 0.0, "City", true));
    invalid("birth.lat", () -> new AstroBirth(TIME, ZONE, Double.NaN, 0.0, "City", true));
    invalid("birth.lon", () -> new AstroBirth(TIME, ZONE, 0.0, 180.1, "City", true));
    invalid("birth.placeLabel", () -> new AstroBirth(TIME, ZONE, 0.0, 0.0, "  ", true));
    invalid("birth.timeKnown", () -> new AstroBirth(TIME, ZONE, 0.0, 0.0, "City", null));
    invalid("label", () -> new AstroProfile(UUID.randomUUID(), "", BIRTH, null));
    invalid("houseSystem", () -> new AstroProfile(UUID.randomUUID(), "Me", BIRTH, "other"));
  }

  @Test
  void a_locked_birth_allows_display_edits_but_not_changes_that_affect_the_chart() {
    var profile = new AstroProfile(UUID.randomUUID(), "Me", BIRTH, null);
    assertThat(profile.houseSystem()).isEqualTo("placidus");
    var displayEdit = new AstroBirth(TIME, ZONE, 10.77, 106.7, "TP. Hồ Chí Minh", true);
    assertThat(profile.update("Updated", displayEdit, "equal", true).houseSystem())
        .isEqualTo("equal");
    var changed = new AstroBirth(TIME, ZONE, 11.0, 106.7, "Sài Gòn", true);
    assertThatThrownBy(() -> profile.update("Updated", changed, "equal", true))
        .isInstanceOf(ProfileLockedException.class);
    assertThat(profile.update("Updated", changed, "equal", false).birth()).isEqualTo(changed);
  }

  private static void invalid(String field, Runnable operation) {
    assertThatThrownBy(operation::run)
        .isInstanceOfSatisfying(
            ProfileValidationException.class,
            failure -> assertThat(failure.field()).isEqualTo(field));
  }
}
