package dev.platform.reading.tuvi.domain.folk;

import dev.platform.reading.tuvi.domain.number.Gender;
import java.util.List;
import java.util.Optional;

/**
 * Folk age omens ("hạn theo tuổi dân gian") of one person for one viewed lunar year: Thái Tuế by
 * age, Tam Tai, sao chiếu mệnh (Cửu Diệu), bát hạn, Kim Lâu and Hoang Ốc.
 *
 * <p>Ages are tuổi mụ (lunar age): {@code viewLunarYear − lunarBirthYear + 1}. The lunar birth year
 * comes from the chart ({@code Chart.lunarBirthYear}), never the solar year of the birth date: a
 * person born 20/01/1995 (before Tết Ất Hợi) has lunar birth year 1994, Tuất. These are folk
 * customs, not tử vi doctrine; callers must present them as "theo cách xem tuổi dân gian".
 *
 * <p>{@link #toString()} redacts {@code tuoiMu}, since it reveals the birth year.
 */
public record FolkAgeOmens(
    int viewLunarYear,
    int tuoiMu,
    Chi birthChi,
    Chi yearChi,
    List<ThaiTueRelation> thaiTue,
    Optional<TamTai> tamTai,
    List<Integer> tamTaiRun,
    Optional<CuuDieu> sao,
    Optional<BatHan> han,
    Optional<KimLau> kimLau,
    Optional<HoangOc> hoangOc) {

  public FolkAgeOmens {
    thaiTue = List.copyOf(thaiTue);
    tamTaiRun = List.copyOf(tamTaiRun);
  }

  /**
   * Omens for a person, or empty when the viewed year is before their birth ({@code tuoiMu < 1}).
   */
  public static Optional<FolkAgeOmens> of(int lunarBirthYear, Gender gender, int viewLunarYear) {
    int tuoiMu = viewLunarYear - lunarBirthYear + 1;
    if (tuoiMu < 1) {
      return Optional.empty();
    }
    Chi birth = Chi.ofLunarYear(lunarBirthYear);
    Chi year = Chi.ofLunarYear(viewLunarYear);
    return Optional.of(
        new FolkAgeOmens(
            viewLunarYear,
            tuoiMu,
            birth,
            year,
            ThaiTueRelation.of(birth, year),
            TamTai.at(birth, viewLunarYear),
            TamTai.nextRun(birth, viewLunarYear),
            CuuDieu.of(tuoiMu, gender),
            BatHan.of(tuoiMu, gender),
            KimLau.of(tuoiMu),
            HoangOc.of(tuoiMu)));
  }

  /**
   * The lunar year a yearly layer stands for: {@code solarYear} when the layer's branch is that
   * year's, {@code solarYear − 1} when it is the previous year's (a date before Tết).
   *
   * @param layerBranch chart-svc branch key of the yearly layer ({@code Zi … Hai})
   * @throws IllegalArgumentException when the branch matches neither year
   */
  public static int viewLunarYear(int solarYear, String layerBranch) {
    Chi branch = Chi.ofChartKey(layerBranch);
    if (Chi.ofLunarYear(solarYear) == branch) {
      return solarYear;
    }
    if (Chi.ofLunarYear(solarYear - 1) == branch) {
      return solarYear - 1;
    }
    throw new IllegalArgumentException(
        "layer branch " + layerBranch + " matches neither " + solarYear + " nor the year before");
  }

  @Override
  public String toString() {
    return "FolkAgeOmens[viewLunarYear="
        + viewLunarYear
        + ", tuoiMu=redacted, birthChi="
        + birthChi
        + ", yearChi="
        + yearChi
        + ", thaiTue="
        + thaiTue
        + ", tamTai="
        + tamTai
        + ", tamTaiRun="
        + tamTaiRun
        + ", sao="
        + sao
        + ", han="
        + han
        + ", kimLau="
        + kimLau
        + ", hoangOc="
        + hoangOc
        + "]";
  }
}
