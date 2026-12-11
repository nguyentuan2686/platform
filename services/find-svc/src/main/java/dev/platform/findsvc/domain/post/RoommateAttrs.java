package dev.platform.findsvc.domain.post;

import java.time.LocalDate;
import java.util.List;

/** Looking for a roommate: wanted areas (or a pin and radius), budget in VND, move-in date. */
public record RoommateAttrs(
    List<String> areas,
    Integer radiusKm,
    WantGender wantGender,
    long budgetMin,
    long budgetMax,
    LocalDate moveInDate,
    boolean hasRoom,
    String school,
    String hometownProvince,
    Integer cleanliness,
    Schedule schedule,
    Tolerance smoking,
    Tolerance pets)
    implements Attributes {

  public RoommateAttrs {
    areas = areas == null ? List.of() : List.copyOf(areas);
  }

  @Override
  public PostDomain domain() {
    return PostDomain.ROOMMATE;
  }
}
