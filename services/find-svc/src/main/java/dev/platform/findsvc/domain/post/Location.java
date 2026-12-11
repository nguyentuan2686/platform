package dev.platform.findsvc.domain.post;

import java.util.List;

/**
 * Where a post is: the new (2025) province code, optionally the old one it was typed as, a free
 * ward, up to five landmarks and an optional pin. Landmarks are never null.
 */
public record Location(
    String provinceNew,
    String provinceOld,
    String ward,
    List<String> landmarks,
    Double lat,
    Double lng) {

  public Location {
    landmarks = landmarks == null ? List.of() : List.copyOf(landmarks);
  }

  public boolean hasPin() {
    return lat != null && lng != null;
  }

  /** The public form: the pin rounded to a 0.005 degree grid (about 500 m). */
  public Location rounded() {
    return new Location(provinceNew, provinceOld, ward, landmarks, round(lat), round(lng));
  }

  private static Double round(Double v) {
    return v == null ? null : Math.round(v * 200) / 200.0;
  }
}
