package dev.platform.reading.tuvi.domain.folk;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Folk Thái Tuế by age: how the birth-year branch meets the branch of the viewed year.
 *
 * <p>Standard tables:
 *
 * <ul>
 *   <li>Trực (năm tuổi): same branch.
 *   <li>Xung (lục xung): branches six apart — Tý-Ngọ, Sửu-Mùi, Dần-Thân, Mão-Dậu, Thìn-Tuất,
 *       Tỵ-Hợi.
 *   <li>Hình (tam hình): two different branches of one group {Dần, Tỵ, Thân}, {Sửu, Tuất, Mùi},
 *       {Tý, Mão}. Self-punishment (Thìn, Ngọ, Dậu, Hợi meeting itself) is not counted on its own,
 *       it is already the birth year.
 *   <li>Hại (lục hại): Tý-Mùi, Sửu-Ngọ, Dần-Tỵ, Mão-Thìn, Thân-Hợi, Dậu-Tuất.
 *   <li>Phá (lục phá): Tý-Dậu, Ngọ-Mão, Thìn-Sửu, Tuất-Mùi, Dần-Hợi, Thân-Tỵ.
 * </ul>
 *
 * A pair can carry several relations (Sửu-Mùi: xung and hình; Dần-Tỵ: hình and hại), so {@link #of}
 * returns a list in the order trực, xung, hình, hại, phá.
 */
public enum ThaiTueRelation {
  TRUC("năm tuổi (trực Thái Tuế)", "Truc"),
  XUNG("xung Thái Tuế", "Xung"),
  HINH("hình Thái Tuế", "Hinh"),
  HAI("hại Thái Tuế", "Hai"),
  PHA("phá Thái Tuế", "Pha");

  private static final List<Set<Chi>> HINH_GROUPS =
      List.of(
          Set.of(Chi.DAN, Chi.TI, Chi.THAN),
          Set.of(Chi.SUU, Chi.TUAT, Chi.MUI),
          Set.of(Chi.TY, Chi.MAO));

  private static final List<Set<Chi>> HAI_PAIRS =
      List.of(
          Set.of(Chi.TY, Chi.MUI),
          Set.of(Chi.SUU, Chi.NGO),
          Set.of(Chi.DAN, Chi.TI),
          Set.of(Chi.MAO, Chi.THIN),
          Set.of(Chi.THAN, Chi.HOI),
          Set.of(Chi.DAU, Chi.TUAT));

  private static final List<Set<Chi>> PHA_PAIRS =
      List.of(
          Set.of(Chi.TY, Chi.DAU),
          Set.of(Chi.NGO, Chi.MAO),
          Set.of(Chi.THIN, Chi.SUU),
          Set.of(Chi.TUAT, Chi.MUI),
          Set.of(Chi.DAN, Chi.HOI),
          Set.of(Chi.THAN, Chi.TI));

  private final String vi;
  private final String key;

  ThaiTueRelation(String vi, String key) {
    this.vi = vi;
    this.key = key;
  }

  /** Vietnamese label, e.g. "xung Thái Tuế". */
  public String vi() {
    return vi;
  }

  /** Stable key: {@code Truc|Xung|Hinh|Hai|Pha}. */
  public String key() {
    return key;
  }

  /**
   * Relations of a birth branch to the viewed year's branch, in order trực, xung, hình, hại, phá.
   */
  public static List<ThaiTueRelation> of(Chi birth, Chi year) {
    List<ThaiTueRelation> out = new ArrayList<>();
    if (birth == year) {
      out.add(TRUC);
      return List.copyOf(out);
    }
    if (Math.abs(birth.ordinal() - year.ordinal()) == 6) {
      out.add(XUNG);
    }
    if (HINH_GROUPS.stream().anyMatch(g -> g.contains(birth) && g.contains(year))) {
      out.add(HINH);
    }
    if (HAI_PAIRS.contains(Set.of(birth, year))) {
      out.add(HAI);
    }
    if (PHA_PAIRS.contains(Set.of(birth, year))) {
      out.add(PHA);
    }
    return List.copyOf(out);
  }
}
