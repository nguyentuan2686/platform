package dev.platform.reading.tuvi.domain.trait;

import java.util.Locale;
import java.util.Optional;

/**
 * Owner-approved personality tags (spec reading-traits §1): 16 strengths first, then 14 weaknesses.
 * The order is the final tie-break. The wording of each tag is the knowledge frame {@code
 * tuvi:frame=trait_<key>} (and {@code trait_advice_<key>} for a weakness).
 */
public enum TraitTag {
  QUYET_DOAN(true),
  DIEM_TINH(true),
  NGAY_THANG(true),
  NHANH_TRI(true),
  BEN_BI(true),
  HOA_NHA(true),
  CO_UY(true),
  NE_NEP(true),
  LINH_HOAT(true),
  NHAN_HAU(true),
  TAI_HOA(true),
  THUC_TE(true),
  SAU_SAC(true),
  NHIET_TINH(true),
  CHU_DAO(true),
  KHOAN_DUNG(true),
  NONG_TINH(false),
  CO_CHAP(false),
  DO_DU(false),
  HAY_LO(false),
  CA_NE(false),
  THAY_DOI(false),
  LIEU_LINH(false),
  KHEP_KIN(false),
  HAM_VUI(false),
  NOI_THANG(false),
  AN_PHAN(false),
  TU_AI(false),
  DOC_DOAN(false),
  CHIN_MUON(false);

  private final boolean strength;

  TraitTag(boolean strength) {
    this.strength = strength;
  }

  public boolean strength() {
    return strength;
  }

  /** Frame id suffix, e.g. {@code quyet_doan}. */
  public String key() {
    return name().toLowerCase(Locale.ROOT);
  }

  /** The opposing tag: equal scores cancel both, so the summary never contradicts itself. */
  public Optional<TraitTag> opposite() {
    return Optional.ofNullable(
        switch (this) {
          case DIEM_TINH -> NONG_TINH;
          case NONG_TINH -> DIEM_TINH;
          case QUYET_DOAN -> DO_DU;
          case DO_DU -> QUYET_DOAN;
          case HOA_NHA -> KHEP_KIN;
          case KHEP_KIN -> HOA_NHA;
          case BEN_BI -> THAY_DOI;
          case THAY_DOI -> BEN_BI;
          case LINH_HOAT -> CO_CHAP;
          case CO_CHAP -> LINH_HOAT;
          case CHU_DAO -> LIEU_LINH;
          case LIEU_LINH -> CHU_DAO;
          case NHIET_TINH -> AN_PHAN;
          case AN_PHAN -> NHIET_TINH;
          default -> null;
        });
  }
}
