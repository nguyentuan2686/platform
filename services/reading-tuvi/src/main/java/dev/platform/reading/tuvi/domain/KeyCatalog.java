package dev.platform.reading.tuvi.domain;

import dev.platform.reading.tuvi.domain.folk.BatHan;
import dev.platform.reading.tuvi.domain.folk.CuuDieu;
import dev.platform.reading.tuvi.domain.folk.HoangOc;
import dev.platform.reading.tuvi.domain.folk.KimLau;
import dev.platform.reading.tuvi.domain.folk.TamTai;
import dev.platform.reading.tuvi.domain.folk.ThaiTueRelation;
import dev.platform.reading.tuvi.domain.number.Band;
import dev.platform.reading.tuvi.domain.number.Element;
import dev.platform.reading.tuvi.domain.number.FolkPairs;
import dev.platform.reading.tuvi.domain.number.NapAm;
import dev.platform.reading.tuvi.domain.number.NumberKind;
import java.util.ArrayList;
import java.util.List;

/**
 * The closed set of knowledge keys the reading can ask for (Plan F1.2b). P1 keys are written for
 * every combination; P2 (star x palace x brightness) only for the palaces in {@link #P2_PALACES}.
 * The value lists mirror the chart-svc contract enums (checked by a test).
 */
public final class KeyCatalog {

  public static final List<String> MAJOR_STARS =
      List.of(
          "TuVi",
          "ThienCo",
          "ThaiDuong",
          "VuKhuc",
          "ThienDong",
          "LiemTrinh",
          "ThienPhu",
          "ThaiAm",
          "ThamLang",
          "CuMon",
          "ThienTuong",
          "ThienLuong",
          "ThatSat",
          "PhaQuan");

  public static final List<String> PALACES =
      List.of(
          "Menh",
          "PhuMau",
          "PhucDuc",
          "DienTrach",
          "QuanLoc",
          "NoBoc",
          "ThienDi",
          "TatAch",
          "TaiBach",
          "TuTuc",
          "PhuThe",
          "HuynhDe");

  public static final List<String> BRIGHTNESS = List.of("Mieu", "Vuong", "Dac", "Binh", "Ham");

  public static final List<String> MUTAGENS = List.of("Loc", "Quyen", "Khoa", "Ky");

  public static final List<String> MARKS = List.of("Tuan", "Triet");

  public static final List<String> P2_PALACES = List.of("Menh", "QuanLoc", "TaiBach", "PhuThe");

  /** Minor stars the yearly verdict reasons on (spec qa-yearly-verdict): one record each. */
  public static final List<String> VERDICT_STARS =
      List.of("HongLoan", "ThienHy", "DaoHoa", "CoThan", "QuaTu");

  /** {@code tuvi:star=<S>} of {@link #VERDICT_STARS}. */
  public static List<KnowledgeKey> verdictStars() {
    return VERDICT_STARS.stream().map(KnowledgeKey::star).toList();
  }

  /**
   * The book's lưu Thái Tuế ring, in ring order (安身命例 安丧门白虎吊客官府四飞星诀): one {@code tuvi:luu=<S>}
   * record each.
   */
  public static final List<String> LUU_THAI_TUE =
      List.of("ThaiTue", "TangMon", "BachHo", "DieuKhach");

  /** {@code tuvi:luu=<S>} of {@link #LUU_THAI_TUE}. */
  public static List<KnowledgeKey> luuThaiTue() {
    return LUU_THAI_TUE.stream().map(KnowledgeKey::luu).toList();
  }

  /**
   * Folk age omens (dân gian): the {@code Intro} gate first, then one key per Tam Tai position,
   * Thái Tuế relation, Cửu Diệu star, bát hạn, Kim Lâu and Hoang Ốc cung = 1 + 3 + 5 + 9 + 8 + 4 +
   * 6 = 36.
   */
  public static List<KnowledgeKey> folk() {
    List<KnowledgeKey> out = new ArrayList<>();
    out.add(KnowledgeKey.folkIntro());
    for (TamTai.Position p : TamTai.Position.values()) {
      out.add(KnowledgeKey.folk(p));
    }
    for (ThaiTueRelation r : ThaiTueRelation.values()) {
      out.add(KnowledgeKey.folk(r));
    }
    for (CuuDieu s : CuuDieu.values()) {
      out.add(KnowledgeKey.folk(s));
    }
    for (BatHan h : BatHan.values()) {
      out.add(KnowledgeKey.folk(h));
    }
    for (KimLau k : KimLau.values()) {
      out.add(KnowledgeKey.folk(k));
    }
    for (HoangOc c : HoangOc.values()) {
      out.add(KnowledgeKey.folk(c));
    }
    return List.copyOf(out);
  }

  private KeyCatalog() {}

  /** 14 stars + 12 palaces + 12 no-major + 24 marks + 48 tu hoa + 168 star-in-palace = 278. */
  public static List<KnowledgeKey> p1() {
    List<KnowledgeKey> out = new ArrayList<>();
    MAJOR_STARS.forEach(s -> out.add(KnowledgeKey.star(s)));
    PALACES.forEach(p -> out.add(KnowledgeKey.palace(p)));
    PALACES.forEach(p -> out.add(KnowledgeKey.palaceNoMajor(p)));
    for (String p : PALACES) {
      MARKS.forEach(m -> out.add(KnowledgeKey.palaceMark(p, m)));
    }
    for (String p : PALACES) {
      MUTAGENS.forEach(m -> out.add(KnowledgeKey.palaceTuhoa(p, m)));
    }
    for (String s : MAJOR_STARS) {
      PALACES.forEach(p -> out.add(KnowledgeKey.star(s, p)));
    }
    return List.copyOf(out);
  }

  /**
   * Number-check reading keys (xem số spec §6): intro 3, mệnh 5, ngũ hành relation 5, quẻ 64, âm
   * dương 3, cung phi 3, nút 3, one per folk pair, band 4, closing = 103.
   */
  public static List<KnowledgeKey> number() {
    List<KnowledgeKey> out = new ArrayList<>();
    for (NumberKind k : NumberKind.values()) {
      out.add(KnowledgeKey.number("intro", k.key()));
    }
    for (Element e : Element.values()) {
      out.add(KnowledgeKey.number("menh", e.key()));
    }
    for (String r : List.of("sinh_nhap", "tuong_hop", "khac_xuat", "sinh_xuat", "khac_nhap")) {
      out.add(KnowledgeKey.number("element", r));
    }
    for (int i = 1; i <= 64; i++) {
      out.add(KnowledgeKey.number("que", Integer.toString(i)));
    }
    for (String a : List.of("can_bang", "hoi_lech", "lech")) {
      out.add(KnowledgeKey.number("amduong", a));
    }
    for (String c : List.of("hop_ca_hai", "hop_mot", "chua_hop")) {
      out.add(KnowledgeKey.number("cungphi", c));
    }
    for (String n : List.of("cao", "vua", "thap")) {
      out.add(KnowledgeKey.number("nut", n));
    }
    FolkPairs.all().forEach(p -> out.add(KnowledgeKey.number("pair", p)));
    for (Band b : Band.values()) {
      out.add(KnowledgeKey.number("band", b.key()));
    }
    out.add(KnowledgeKey.numberClosing());
    return List.copyOf(out);
  }

  /** The 30 Mệnh nạp âm readings (spec reading-traits §5), in 60-year cycle order. */
  public static List<KnowledgeKey> napam() {
    List<KnowledgeKey> out = new ArrayList<>();
    for (int y = 1984; y < 2044; y += 2) {
      out.add(KnowledgeKey.napam(NapAm.key(y)));
    }
    return List.copyOf(out);
  }

  /** Star x brightness keys for one palace: 14 x 5 = 70. */
  public static List<KnowledgeKey> p2(String palace) {
    List<KnowledgeKey> out = new ArrayList<>();
    for (String s : MAJOR_STARS) {
      BRIGHTNESS.forEach(b -> out.add(KnowledgeKey.star(s, palace, b)));
    }
    return List.copyOf(out);
  }
}
