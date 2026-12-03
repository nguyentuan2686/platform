package dev.platform.identity.domain;

import java.util.Set;
import java.util.UUID;

/** A chart profile for the astrology site. */
public record AstroProfile(UUID id, String label, AstroBirth birth, String houseSystem) {

  private static final Set<String> HOUSE_SYSTEMS = Set.of("placidus", "whole-sign", "equal");

  public AstroProfile {
    if (label == null
        || label.isBlank()
        || label.codePointCount(0, label.length()) > ChartProfile.MAX_LABEL) {
      throw new ProfileValidationException("label", "label must be 1 to 40 characters");
    }
    if (birth == null) {
      throw new ProfileValidationException("birth", "birth is required");
    }
    if (houseSystem == null) {
      houseSystem = "placidus";
    } else if (!HOUSE_SYSTEMS.contains(houseSystem)) {
      throw new ProfileValidationException(
          "houseSystem", "houseSystem must be placidus, whole-sign or equal");
    }
  }

  public AstroProfile update(
      String label, AstroBirth birth, String houseSystem, boolean birthLocked) {
    AstroProfile updated = new AstroProfile(id, label, birth, houseSystem);
    if (birthLocked && !this.birth.hasSameChartFacts(updated.birth)) {
      throw new ProfileLockedException();
    }
    return updated;
  }

  @Override
  public String toString() {
    return "AstroProfile[redacted]";
  }
}
