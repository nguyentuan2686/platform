package dev.platform.reading.tuvi.domain.folk;

import dev.platform.reading.tuvi.domain.number.Gender;
import java.util.Optional;

/**
 * Folk sao chiếu mệnh (Cửu Diệu): one of nine stars by tuổi mụ and gender, in a nine-year cycle.
 *
 * <p>Formula: {@code i = floorMod(tuổiMụ − 10, 9)}, read in the male or female order below. No star
 * under tuổi mụ 10 (the common tables start at 10).
 *
 * <ul>
 *   <li>Male: La Hầu, Thổ Tú, Thủy Diệu, Thái Bạch, Thái Dương, Vân Hớn, Kế Đô, Thái Âm, Mộc Đức.
 *   <li>Female: Kế Đô, Vân Hớn, Mộc Đức, Thái Âm, Thổ Tú, La Hầu, Thái Dương, Thái Bạch, Thủy Diệu.
 * </ul>
 *
 * <p>Source: the common table of Vietnamese lịch vạn niên; checked against the 2027 table of
 * xemlicham.com/sao-han/2027 for people born 1992–2000, all nine male and female positions match.
 * "Vân Hớn" is also written "Vân Hán".
 */
public enum CuuDieu {
  LA_HAU("La Hầu", "LaHau"),
  THO_TU("Thổ Tú", "ThoTu"),
  THUY_DIEU("Thủy Diệu", "ThuyDieu"),
  THAI_BACH("Thái Bạch", "ThaiBach"),
  THAI_DUONG("Thái Dương", "ThaiDuong"),
  VAN_HON("Vân Hớn", "VanHon"),
  KE_DO("Kế Đô", "KeDo"),
  THAI_AM("Thái Âm", "ThaiAm"),
  MOC_DUC("Mộc Đức", "MocDuc");

  private static final CuuDieu[] MALE = {
    LA_HAU, THO_TU, THUY_DIEU, THAI_BACH, THAI_DUONG, VAN_HON, KE_DO, THAI_AM, MOC_DUC
  };
  private static final CuuDieu[] FEMALE = {
    KE_DO, VAN_HON, MOC_DUC, THAI_AM, THO_TU, LA_HAU, THAI_DUONG, THAI_BACH, THUY_DIEU
  };

  private final String vi;
  private final String key;

  CuuDieu(String vi, String key) {
    this.vi = vi;
    this.key = key;
  }

  public String vi() {
    return vi;
  }

  public String key() {
    return key;
  }

  /** The star of this tuổi mụ and gender; empty under 10. */
  public static Optional<CuuDieu> of(int tuoiMu, Gender gender) {
    if (tuoiMu < 10) {
      return Optional.empty();
    }
    int i = Math.floorMod(tuoiMu - 10, 9);
    return Optional.of(gender == Gender.FEMALE ? FEMALE[i] : MALE[i]);
  }
}
