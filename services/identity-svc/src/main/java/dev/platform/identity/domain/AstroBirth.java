package dev.platform.identity.domain;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.regex.Pattern;

/** User-supplied birth data for the astrology chart engine. */
public record AstroBirth(
    String birth, String zone, Double lat, Double lon, String placeLabel, Boolean timeKnown) {

  private static final Pattern DATE_TIME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}");

  public AstroBirth {
    if (birth == null || !DATE_TIME.matcher(birth).matches()) {
      throw new ProfileValidationException("birth.birth", "birth must be yyyy-MM-ddTHH:mm");
    }
    int year;
    try {
      year = LocalDateTime.parse(birth).getYear();
    } catch (DateTimeException e) {
      throw new ProfileValidationException("birth.birth", "birth is not a valid date and time");
    }
    if (year < 1900 || year > 2100) {
      throw new ProfileValidationException("birth.birth", "year must be between 1900 and 2100");
    }
    if (zone == null || !ZoneId.getAvailableZoneIds().contains(zone)) {
      throw new ProfileValidationException("birth.zone", "zone is not a known IANA zone");
    }
    lat = coordinate(lat, 90, "birth.lat");
    lon = coordinate(lon, 180, "birth.lon");
    if (placeLabel == null
        || placeLabel.isBlank()
        || placeLabel.codePointCount(0, placeLabel.length()) > 80) {
      throw new ProfileValidationException(
          "birth.placeLabel", "place label must be 1 to 80 characters");
    }
    if (timeKnown == null) {
      throw new ProfileValidationException("birth.timeKnown", "timeKnown is required");
    }
  }

  private static double coordinate(Double value, int limit, String field) {
    if (value == null || !Double.isFinite(value) || Math.abs(value) > limit) {
      throw new ProfileValidationException(
          field, "coordinate must be between " + -limit + " and " + limit);
    }
    return value == 0.0 ? 0.0 : value;
  }

  /** Display-name corrections are allowed after the chart facts are locked. */
  boolean hasSameChartFacts(AstroBirth other) {
    return birth.equals(other.birth)
        && zone.equals(other.zone)
        && lat.equals(other.lat)
        && lon.equals(other.lon)
        && timeKnown.equals(other.timeKnown);
  }

  @Override
  public String toString() {
    return "AstroBirth[redacted]";
  }
}
