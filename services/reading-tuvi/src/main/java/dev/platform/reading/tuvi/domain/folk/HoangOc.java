package dev.platform.reading.tuvi.domain.folk;

import java.util.Optional;

/**
 * Folk Hoang Ốc: six palaces counted by tuổi mụ (Nhất Cát, Nhì Nghi, Tam Địa Sát, Tứ Tấn Tài, Ngũ
 * Thọ Tử, Lục Hoang Ốc).
 *
 * <p>Common counting: tuổi 10 starts at Nhất Cát, 20 at Nhì Nghi, 30 Tam Địa Sát, 40 Tứ Tấn Tài, 50
 * Ngũ Thọ Tử, 60 Lục Hoang Ốc, 70 back to Nhất Cát; from the round age each further year counts one
 * palace on. Formula: {@code i = floorMod(tuổiMụ / 10 − 1 + tuổiMụ % 10, 6)}. Tam Địa Sát, Ngũ Thọ
 * Tử and Lục Hoang Ốc are the bad palaces. Not computed under tuổi mụ 10.
 *
 * <p>Source: the common articles (wiki.batdongsan.com.vn, hoatieu.vn); their examples put 45 at Tam
 * Địa Sát and 33 at Lục Hoang Ốc.
 */
public enum HoangOc {
  NHAT_CAT("Nhất Cát", "NhatCat", false),
  NHI_NGHI("Nhì Nghi", "NhiNghi", false),
  TAM_DIA_SAT("Tam Địa Sát", "TamDiaSat", true),
  TU_TAN_TAI("Tứ Tấn Tài", "TuTanTai", false),
  NGU_THO_TU("Ngũ Thọ Tử", "NguThoTu", true),
  LUC_HOANG_OC("Lục Hoang Ốc", "LucHoangOc", true);

  private final String vi;
  private final String key;
  private final boolean bad;

  HoangOc(String vi, String key, boolean bad) {
    this.vi = vi;
    this.key = key;
    this.bad = bad;
  }

  public String vi() {
    return vi;
  }

  public String key() {
    return key;
  }

  /** True for Tam Địa Sát, Ngũ Thọ Tử and Lục Hoang Ốc. */
  public boolean bad() {
    return bad;
  }

  /** The palace of this tuổi mụ; empty under 10. */
  public static Optional<HoangOc> of(int tuoiMu) {
    if (tuoiMu < 10) {
      return Optional.empty();
    }
    return Optional.of(values()[Math.floorMod(tuoiMu / 10 - 1 + tuoiMu % 10, 6)]);
  }
}
