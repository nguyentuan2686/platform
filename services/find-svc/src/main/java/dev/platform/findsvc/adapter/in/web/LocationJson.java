package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.domain.post.Location;
import java.util.List;

/** {@code location} in requests and responses. */
public record LocationJson(
    @JsonProperty("province_new") String provinceNew,
    @JsonProperty("province_old") String provinceOld,
    String ward,
    List<String> landmarks,
    Double lat,
    Double lng) {

  static LocationJson of(Location l) {
    return new LocationJson(
        l.provinceNew(), l.provinceOld(), l.ward(), l.landmarks(), l.lat(), l.lng());
  }

  Location toDomain() {
    return new Location(provinceNew, provinceOld, ward, landmarks, lat, lng);
  }
}
