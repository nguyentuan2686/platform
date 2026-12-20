package dev.platform.reading.tuvi.domain.folk;

import java.util.List;
import java.util.Optional;

/**
 * Folk Tam Tai: three consecutive years of caution, set by the tam hợp group of the birth branch.
 *
 * <ul>
 *   <li>Thân, Tý, Thìn: years Dần, Mão, Thìn.
 *   <li>Dần, Ngọ, Tuất: years Thân, Dậu, Tuất.
 *   <li>Hợi, Mão, Mùi: years Tỵ, Ngọ, Mùi.
 *   <li>Tỵ, Dậu, Sửu: years Hợi, Tý, Sửu.
 * </ul>
 *
 * The group is {@code birth % 4} (0 Thân-Tý-Thìn, 1 Tỵ-Dậu-Sửu, 2 Dần-Ngọ-Tuất, 3 Hợi-Mão-Mùi) and
 * the first Tam Tai branch is {@code floorMod(2 − 3 × group, 12)}: Dần, Hợi, Thân, Tỵ. Years are
 * lunar years.
 *
 * @param position first, middle or last year of the run
 * @param years the three lunar years of the run, ascending
 */
public record TamTai(Position position, List<Integer> years) {

  public TamTai {
    years = List.copyOf(years);
  }

  /** Place of a year inside its Tam Tai run. */
  public enum Position {
    DAU("năm đầu", "Dau"),
    GIUA("năm giữa", "Giua"),
    CUOI("năm cuối", "Cuoi");

    private final String vi;
    private final String key;

    Position(String vi, String key) {
      this.vi = vi;
      this.key = key;
    }

    public String vi() {
      return vi;
    }

    public String key() {
      return key;
    }
  }

  /** The Tam Tai of {@code viewLunarYear} for this birth branch, empty when the year is not one. */
  public static Optional<TamTai> at(Chi birth, int viewLunarYear) {
    int offset = offsetInRun(birth, viewLunarYear);
    if (offset > 2) {
      return Optional.empty();
    }
    return Optional.of(new TamTai(Position.values()[offset], run(viewLunarYear - offset)));
  }

  /** The three years of the run the viewed year is in, or else of the next run. */
  public static List<Integer> nextRun(Chi birth, int viewLunarYear) {
    int offset = offsetInRun(birth, viewLunarYear);
    int first = offset <= 2 ? viewLunarYear - offset : viewLunarYear + (12 - offset);
    return run(first);
  }

  /**
   * Steps (0..11) from the first Tam Tai branch of this birth branch to the viewed year's branch.
   */
  private static int offsetInRun(Chi birth, int viewLunarYear) {
    int firstChi = Math.floorMod(2 - 3 * (birth.ordinal() % 4), 12);
    return Math.floorMod(Chi.ofLunarYear(viewLunarYear).ordinal() - firstChi, 12);
  }

  private static List<Integer> run(int first) {
    return List.of(first, first + 1, first + 2);
  }
}
