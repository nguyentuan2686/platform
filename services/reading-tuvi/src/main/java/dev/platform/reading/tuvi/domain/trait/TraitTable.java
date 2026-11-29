package dev.platform.reading.tuvi.domain.trait;

import static dev.platform.reading.tuvi.domain.trait.TraitTag.*;

import java.util.List;
import java.util.Map;

/**
 * The owner-approved point table of the personality summary (spec reading-traits §1, Q1 and Q2 of
 * 2026-11-29). Values are copied from the reviewed draft; tests pin them.
 */
public final class TraitTable {

  /** Points per tag of the Mệnh nạp âm. */
  public static final int NAPAM = 2;

  /** Points per tag of each major star in Mệnh. */
  public static final int MENH_STAR = 3;

  /** Points per tag of each Thiên Di major star borrowed by an empty Mệnh. */
  public static final int BORROWED = 2;

  /** linh_hoat points of an empty Mệnh (shaped by surroundings). */
  public static final int BORROWED_LINH_HOAT = 2;

  /** Points per tag of each major star in the Thân palace (when it is not Mệnh). */
  public static final int THAN = 1;

  /** chin_muon points of Tuần and/or Triệt on Mệnh (counted once). */
  public static final int MARK_CHIN_MUON = 2;

  /** A natal mutagen on any star of Mệnh. */
  public static final Map<String, Map<TraitTag, Integer>> MUTAGEN =
      Map.of(
          "Loc", Map.of(HOA_NHA, 2),
          "Quyen", Map.of(CO_UY, 2, DOC_DOAN, 1),
          "Khoa", Map.of(SAU_SAC, 2, NE_NEP, 1),
          "Ky", Map.of(HAY_LO, 3));

  /** Two strengths and one weakness. */
  public record Traits(List<TraitTag> strengths, TraitTag weakness) {

    public Traits {
      strengths = List.copyOf(strengths);
    }
  }

  private static final Map<String, Traits> STARS =
      Map.ofEntries(
          Map.entry("TuVi", t(KHOAN_DUNG, CO_UY, DOC_DOAN)),
          Map.entry("ThienCo", t(NHANH_TRI, SAU_SAC, THAY_DOI)),
          Map.entry("ThaiDuong", t(NHIET_TINH, NGAY_THANG, TU_AI)),
          Map.entry("VuKhuc", t(THUC_TE, QUYET_DOAN, CO_CHAP)),
          Map.entry("ThienDong", t(HOA_NHA, NHAN_HAU, AN_PHAN)),
          Map.entry("LiemTrinh", t(NGAY_THANG, NE_NEP, NONG_TINH)),
          Map.entry("ThienPhu", t(DIEM_TINH, CHU_DAO, AN_PHAN)),
          Map.entry("ThaiAm", t(TAI_HOA, HOA_NHA, KHEP_KIN)),
          Map.entry("ThamLang", t(NHIET_TINH, LINH_HOAT, HAM_VUI)),
          Map.entry("CuMon", t(SAU_SAC, NGAY_THANG, NOI_THANG)),
          Map.entry("ThienTuong", t(NHAN_HAU, NE_NEP, CA_NE)),
          Map.entry("ThienLuong", t(NHAN_HAU, NGAY_THANG, CO_CHAP)),
          Map.entry("ThatSat", t(QUYET_DOAN, BEN_BI, NONG_TINH)),
          Map.entry("PhaQuan", t(QUYET_DOAN, LINH_HOAT, LIEU_LINH)));

  private static final Map<String, Traits> NAPAMS =
      Map.ofEntries(
          Map.entry("HaiTrungKim", t(DIEM_TINH, BEN_BI, KHEP_KIN)),
          Map.entry("LuTrungHoa", t(NHIET_TINH, BEN_BI, DOC_DOAN)),
          Map.entry("DaiLamMoc", t(KHOAN_DUNG, NHAN_HAU, AN_PHAN)),
          Map.entry("LoBangTho", t(BEN_BI, HOA_NHA, CA_NE)),
          Map.entry("KiemPhongKim", t(QUYET_DOAN, NGAY_THANG, NOI_THANG)),
          Map.entry("SonDauHoa", t(NGAY_THANG, NHIET_TINH, NONG_TINH)),
          Map.entry("GianHaThuy", t(BEN_BI, SAU_SAC, TU_AI)),
          Map.entry("ThanhDauTho", t(NE_NEP, CO_UY, CO_CHAP)),
          Map.entry("BachLapKim", t(TAI_HOA, CHU_DAO, HAY_LO)),
          Map.entry("DuongLieuMoc", t(LINH_HOAT, TAI_HOA, DO_DU)),
          Map.entry("TuyenTrungThuy", t(SAU_SAC, NHAN_HAU, KHEP_KIN)),
          Map.entry("OcThuongTho", t(CHU_DAO, NHAN_HAU, HAY_LO)),
          Map.entry("TichLichHoa", t(QUYET_DOAN, NHIET_TINH, NONG_TINH)),
          Map.entry("TungBachMoc", t(BEN_BI, NGAY_THANG, CO_CHAP)),
          Map.entry("TruongLuuThuy", t(BEN_BI, LINH_HOAT, THAY_DOI)),
          Map.entry("SaTrungKim", t(BEN_BI, SAU_SAC, CHIN_MUON)),
          Map.entry("SonHaHoa", t(HOA_NHA, NHIET_TINH, TU_AI)),
          Map.entry("BinhDiaMoc", t(HOA_NHA, THUC_TE, AN_PHAN)),
          Map.entry("BichThuongTho", t(NE_NEP, CHU_DAO, KHEP_KIN)),
          Map.entry("KimBachKim", t(TAI_HOA, THUC_TE, TU_AI)),
          Map.entry("PhuDangHoa", t(CHU_DAO, SAU_SAC, HAY_LO)),
          Map.entry("ThienHaThuy", t(KHOAN_DUNG, NHAN_HAU, THAY_DOI)),
          Map.entry("DaiTrachTho", t(KHOAN_DUNG, DIEM_TINH, AN_PHAN)),
          Map.entry("ThoaXuyenKim", t(TAI_HOA, HOA_NHA, TU_AI)),
          Map.entry("TangDoMoc", t(BEN_BI, NHAN_HAU, CA_NE)),
          Map.entry("DaiKheThuy", t(NHIET_TINH, LINH_HOAT, LIEU_LINH)),
          Map.entry("SaTrungTho", t(LINH_HOAT, THUC_TE, DO_DU)),
          Map.entry("ThienThuongHoa", t(NHIET_TINH, KHOAN_DUNG, DOC_DOAN)),
          Map.entry("ThachLuuMoc", t(BEN_BI, QUYET_DOAN, CO_CHAP)),
          Map.entry("DaiHaiThuy", t(KHOAN_DUNG, LINH_HOAT, LIEU_LINH)));

  /**
   * The leading trait of each nạp âm: the first trait its own reading line names (owner decision
   * 2026-11-29: the summary always keeps it, so it never contradicts the nạp âm line).
   */
  private static final Map<String, TraitTag> NAPAM_LEADS =
      Map.ofEntries(
          Map.entry("HaiTrungKim", DIEM_TINH),
          Map.entry("LuTrungHoa", NHIET_TINH),
          Map.entry("DaiLamMoc", KHOAN_DUNG),
          Map.entry("LoBangTho", HOA_NHA),
          Map.entry("KiemPhongKim", QUYET_DOAN),
          Map.entry("SonDauHoa", NONG_TINH),
          Map.entry("GianHaThuy", BEN_BI),
          Map.entry("ThanhDauTho", NE_NEP),
          Map.entry("BachLapKim", TAI_HOA),
          Map.entry("DuongLieuMoc", LINH_HOAT),
          Map.entry("TuyenTrungThuy", SAU_SAC),
          Map.entry("OcThuongTho", CHU_DAO),
          Map.entry("TichLichHoa", QUYET_DOAN),
          Map.entry("TungBachMoc", BEN_BI),
          Map.entry("TruongLuuThuy", BEN_BI),
          Map.entry("SaTrungKim", BEN_BI),
          Map.entry("SonHaHoa", HOA_NHA),
          Map.entry("BinhDiaMoc", HOA_NHA),
          Map.entry("BichThuongTho", NE_NEP),
          Map.entry("KimBachKim", TAI_HOA),
          Map.entry("PhuDangHoa", CHU_DAO),
          Map.entry("ThienHaThuy", KHOAN_DUNG),
          Map.entry("DaiTrachTho", DIEM_TINH),
          Map.entry("ThoaXuyenKim", TAI_HOA),
          Map.entry("TangDoMoc", BEN_BI),
          Map.entry("DaiKheThuy", NHIET_TINH),
          Map.entry("SaTrungTho", LINH_HOAT),
          Map.entry("ThienThuongHoa", NHIET_TINH),
          Map.entry("ThachLuuMoc", QUYET_DOAN),
          Map.entry("DaiHaiThuy", KHOAN_DUNG));

  private TraitTable() {}

  private static Traits t(TraitTag s1, TraitTag s2, TraitTag w) {
    return new Traits(List.of(s1, s2), w);
  }

  /** Traits of a major star (chart-svc star key, e.g. {@code ThatSat}). */
  public static Traits star(String starKey) {
    return lookup(STARS, starKey, "star");
  }

  /** Traits of a nạp âm ({@code NapAm.key}, e.g. {@code SonDauHoa}). */
  public static Traits napAm(String napAmKey) {
    return lookup(NAPAMS, napAmKey, "nap am");
  }

  /** The nạp âm's leading trait, one of its three tags. */
  public static TraitTag napAmLead(String napAmKey) {
    TraitTag lead = NAPAM_LEADS.get(napAmKey);
    if (lead == null) {
      throw new IllegalArgumentException("no traits for nap am " + napAmKey);
    }
    return lead;
  }

  /** Brightness adjustment of one star tag: Miếu/Vượng S +1, Bình S −1, Hãm S −1 and W +1. */
  public static int brightnessDelta(String brightness, boolean strength) {
    if (brightness == null) {
      return 0;
    }
    return switch (brightness) {
      case "Mieu", "Vuong" -> strength ? 1 : 0;
      case "Binh" -> strength ? -1 : 0;
      case "Ham" -> strength ? -1 : 1;
      default -> 0;
    };
  }

  private static Traits lookup(Map<String, Traits> table, String key, String what) {
    Traits t = table.get(key);
    if (t == null) {
      throw new IllegalArgumentException("no traits for " + what + " " + key);
    }
    return t;
  }
}
