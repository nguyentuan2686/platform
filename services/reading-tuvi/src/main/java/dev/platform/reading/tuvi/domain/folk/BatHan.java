package dev.platform.reading.tuvi.domain.folk;

import dev.platform.reading.tuvi.domain.number.Gender;
import java.util.Optional;

/**
 * Folk bát hạn (the eight hạn that go with the sao chiếu mệnh), by tuổi mụ and gender.
 *
 * <p>Formula: {@code k = tuổiMụ − tuổiMụ / 10} (integer division), {@code i = floorMod(k − 10, 8)},
 * read in the male or female order below. So every round age (20, 30 … 90) keeps the hạn of the age
 * before it. No hạn under tuổi mụ 11 (the common tables start at 11).
 *
 * <ul>
 *   <li>Male: Tam Kheo, Ngũ Mộ, Thiên Tinh, Toán Tận, Thiên La, Địa Võng, Diêm Vương, Huỳnh Tuyền.
 *   <li>Female: Thiên Tinh, Ngũ Mộ, Tam Kheo, Huỳnh Tuyền, Diêm Vương, Địa Võng, Thiên La, Toán
 *       Tận.
 * </ul>
 *
 * <p>Source: the age table of hoatieu.vn ("Bảng tính sao hạn"); male and female born 1971, year
 * 2026, tuổi mụ 56, get Ngũ Mộ, matching ngaydep.com. Some books put male tuổi 10 at Huỳnh Tuyền;
 * that variant is not used.
 */
public enum BatHan {
  HUYNH_TUYEN("Huỳnh Tuyền", "HuynhTuyen"),
  TAM_KHEO("Tam Kheo", "TamKheo"),
  NGU_MO("Ngũ Mộ", "NguMo"),
  THIEN_TINH("Thiên Tinh", "ThienTinh"),
  TOAN_TAN("Toán Tận", "ToanTan"),
  THIEN_LA("Thiên La", "ThienLa"),
  DIA_VONG("Địa Võng", "DiaVong"),
  DIEM_VUONG("Diêm Vương", "DiemVuong");

  private static final BatHan[] MALE = {
    TAM_KHEO, NGU_MO, THIEN_TINH, TOAN_TAN, THIEN_LA, DIA_VONG, DIEM_VUONG, HUYNH_TUYEN
  };
  private static final BatHan[] FEMALE = {
    THIEN_TINH, NGU_MO, TAM_KHEO, HUYNH_TUYEN, DIEM_VUONG, DIA_VONG, THIEN_LA, TOAN_TAN
  };

  private final String vi;
  private final String key;

  BatHan(String vi, String key) {
    this.vi = vi;
    this.key = key;
  }

  public String vi() {
    return vi;
  }

  public String key() {
    return key;
  }

  /** The hạn of this tuổi mụ and gender; empty under 11. */
  public static Optional<BatHan> of(int tuoiMu, Gender gender) {
    if (tuoiMu < 11) {
      return Optional.empty();
    }
    int k = tuoiMu - tuoiMu / 10;
    int i = Math.floorMod(k - 10, 8);
    return Optional.of(gender == Gender.FEMALE ? FEMALE[i] : MALE[i]);
  }
}
