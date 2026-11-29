package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.StarPlacement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The computed verdict of one topic in one calendar year (spec {@code
 * 2026-11-29-qa-yearly-verdict-design.md}, point table approved by the owner). Pure: chart facts
 * in, a level and its reasons out. The model or the extractive template only words it.
 *
 * <p>P is the topic's palace (the lưu niên palace for Vận năm), TP its tam phương tứ chính: P, the
 * opposite palace and the two trines (by branch). Points: the year's Hóa Lộc on a star in P +2, in
 * the rest of TP +1; Hóa Quyền or Khoa in P +1; Hóa Kỵ in P −2, in the rest of TP −1; the lưu niên
 * palace is P +1; the year's Hóa Lộc or Kỵ on the lưu niên palace (when it is not P) ±1; that
 * year's đại hạn in TP with natal Hóa Lộc or Kỵ there ±1 each; P in Tuần −1, in Triệt −1. For tình
 * duyên also Hồng Loan, Thiên Hỷ, Đào Hoa (natal, or the year's lưu stars) in the lưu niên palace
 * or TP +1 each, at most +2 together, and Cô Thần, Quả Tú in the lưu niên palace or P −1 each.
 * Levels: ≥ 4 rất thuận, 2–3 thuận, −1–1 bình, −3–−2 trắc trở, ≤ −4 nhiều trắc trở.
 */
public final class YearlyVerdict {

  /** At most this many reasons are stated, the strongest first. */
  public static final int MAX_REASONS = 3;

  private static final int LOVE_STARS_CAP = 2;

  /** Every {@link Reason#code()}; each has a frame {@code verdict_reason_<code>}. */
  public static final List<String> REASON_CODES =
      List.of(
          "loc_on_topic",
          "quyen_on_topic",
          "khoa_on_topic",
          "ky_on_topic",
          "loc_on_tam_phuong",
          "ky_on_tam_phuong",
          "loc_on_luu_menh",
          "ky_on_luu_menh",
          "year_on_topic",
          "decade_loc",
          "decade_ky",
          "tuan_on_topic",
          "triet_on_topic",
          "love_star",
          "lonely_star",
          "none");

  /** Chart-svc branch ids in order; the opposite palace is +6, the trines +4 and +8. */
  private static final List<String> BRANCHES =
      List.of("Zi", "Chou", "Yin", "Mao", "Chen", "Si", "Wu", "Wei", "Shen", "You", "Xu", "Hai");

  static final Map<String, String> MUTAGEN_VI =
      Map.of("Loc", "Lộc", "Quyen", "Quyền", "Khoa", "Khoa", "Ky", "Kỵ");
  static final Map<String, String> LOVE_STARS =
      Map.of("HongLoan", "Hồng Loan", "ThienHy", "Thiên Hỷ", "DaoHoa", "Đào Hoa");
  static final Map<String, String> LONELY_STARS = Map.of("CoThan", "Cô Thần", "QuaTu", "Quả Tú");

  private YearlyVerdict() {}

  /** The five levels, best first; {@code wordVi} is what the answer must say. */
  public enum Level {
    RAT_THUAN("rất thuận"),
    THUAN("thuận"),
    BINH("bình"),
    TRAC_TRO("trắc trở"),
    NHIEU_TRAC_TRO("nhiều trắc trở");

    private final String wordVi;

    Level(String wordVi) {
      this.wordVi = wordVi;
    }

    public String wordVi() {
      return wordVi;
    }

    /** {@code rat_thuan}, {@code thuan}, ...: frame keys and log labels. */
    public String wire() {
      return name().toLowerCase(Locale.ROOT);
    }

    static Level of(int score) {
      if (score >= 4) {
        return RAT_THUAN;
      }
      if (score >= 2) {
        return THUAN;
      }
      if (score >= -1) {
        return BINH;
      }
      if (score >= -3) {
        return TRAC_TRO;
      }
      return NHIEU_TRAC_TRO;
    }
  }

  /**
   * One scored chart fact: {@code code} names the rule (frame {@code verdict_reason_<code>}),
   * {@code factVi} the fact itself in Vietnamese, {@code star} the star key behind it (a knowledge
   * key {@code tuvi:star=<star>}), empty when none.
   */
  public record Reason(String code, int points, String factVi, String star) {}

  /** The verdict of {@code topic} in {@code year}. */
  public record Verdict(int year, QaTopic topic, Level level, int score, List<Reason> reasons) {
    public Verdict {
      reasons = List.copyOf(reasons);
    }

    /**
     * What the year is about, named by its strongest reason: {@code daohoa} (a love star), {@code
     * ky} (a Hóa Kỵ), {@code loc} (a Hóa Lộc), else empty. It picks the outcome frame {@code
     * verdict_<topic>_<level>_<situation>} before the generic one.
     */
    public String situation() {
      if (reasons.isEmpty()) {
        return "";
      }
      String code = reasons.getFirst().code();
      if (code.equals("love_star")) {
        return "daohoa";
      }
      if (code.startsWith("ky_") || code.equals("decade_ky")) {
        return "ky";
      }
      if (code.startsWith("loc_") || code.equals("decade_loc")) {
        return "loc";
      }
      return "";
    }
  }

  /** {@code layer}: chart-svc's yearly layer of {@code year}. */
  public static Verdict of(Chart chart, QaTopic topic, int year, FlowLayer layer) {
    Palace luuNien = chart.palace(layer.palaceKey());
    Palace p = topic == QaTopic.VanNam ? luuNien : chart.palace(mainPalace(topic));
    Set<String> tp = tamPhuong(chart, p);
    List<Reason> all = new ArrayList<>();

    for (FlowLayer.Mutagen m : layer.mutagens()) {
      Optional<Palace> where = starPalace(chart, m.star());
      if (where.isEmpty()) {
        continue;
      }
      Palace sp = where.get();
      String hoa = "Hóa " + MUTAGEN_VI.getOrDefault(m.mutagen(), m.mutagen()) + " năm (";
      String star = starName(chart, m.star()) + ")";
      if (sp.key().equals(p.key())) {
        int pts =
            switch (m.mutagen()) {
              case "Loc" -> 2;
              case "Quyen", "Khoa" -> 1;
              case "Ky" -> -2;
              default -> 0;
            };
        if (pts != 0) {
          all.add(
              new Reason(
                  code(m.mutagen(), "on_topic"), pts, hoa + star + " vào cung " + p.nameVi(), ""));
        }
      } else if (tp.contains(sp.key())) {
        int pts = m.mutagen().equals("Loc") ? 1 : m.mutagen().equals("Ky") ? -1 : 0;
        if (pts != 0) {
          all.add(
              new Reason(
                  code(m.mutagen(), "on_tam_phuong"),
                  pts,
                  hoa + star + " ở " + relation(chart, sp, p),
                  ""));
        }
      }
      if (!luuNien.key().equals(p.key()) && sp.key().equals(luuNien.key())) {
        int pts = m.mutagen().equals("Loc") ? 1 : m.mutagen().equals("Ky") ? -1 : 0;
        if (pts != 0) {
          Reason last = all.isEmpty() ? null : all.getLast();
          if (last != null && tp.contains(sp.key()) && last.factVi().startsWith(hoa + star)) {
            // the same Hóa scored on tam phương and on the lưu niên palace: one reason, both points
            all.set(
                all.size() - 1,
                new Reason(
                    last.code(),
                    last.points() + pts,
                    last.factVi() + ", cũng là lưu niên của năm",
                    ""));
          } else {
            all.add(
                new Reason(
                    code(m.mutagen(), "on_luu_menh"),
                    pts,
                    hoa + star + " vào lưu niên (cung " + luuNien.nameVi() + ")",
                    ""));
          }
        }
      }
    }

    if (topic != QaTopic.VanNam && luuNien.key().equals(p.key())) {
      all.add(
          new Reason(
              "year_on_topic", 1, "lưu niên năm " + year + " đi vào đúng cung " + p.nameVi(), ""));
    }

    decadeAt(chart, year)
        .filter(d -> tp.contains(d.key()))
        .ifPresent(
            d -> {
              for (StarPlacement s : starsOf(d)) {
                if ("Loc".equals(s.mutagen())) {
                  all.add(
                      new Reason(
                          "decade_loc",
                          1,
                          "đại hạn ở cung " + d.nameVi() + " có " + s.nameVi() + " Hóa Lộc",
                          ""));
                } else if ("Ky".equals(s.mutagen())) {
                  all.add(
                      new Reason(
                          "decade_ky",
                          -1,
                          "đại hạn ở cung " + d.nameVi() + " có " + s.nameVi() + " Hóa Kỵ",
                          ""));
                }
              }
            });

    if (chart.inTuan(p)) {
      all.add(new Reason("tuan_on_topic", -1, "cung " + p.nameVi() + " gặp Tuần", ""));
    }
    if (chart.inTriet(p)) {
      all.add(new Reason("triet_on_topic", -1, "cung " + p.nameVi() + " gặp Triệt", ""));
    }

    if (topic == QaTopic.TinhDuyen) {
      loveStars(chart, layer, luuNien, p, tp, all);
    }

    int score = all.stream().mapToInt(Reason::points).sum();
    List<Reason> reasons =
        all.stream()
            .sorted(Comparator.comparingInt((Reason r) -> -Math.abs(r.points())))
            .limit(MAX_REASONS)
            .toList();
    if (reasons.isEmpty()) {
      reasons =
          List.of(
              new Reason(
                  "none",
                  0,
                  "năm "
                      + year
                      + " không có sao nào của năm tác động vào cung "
                      + p.nameVi()
                      + " và tam phương của cung ấy",
                  ""));
    }
    return new Verdict(year, topic, Level.of(score), score, reasons);
  }

  /** The topic's own palace: the first of its base palaces. */
  static String mainPalace(QaTopic topic) {
    return switch (topic) {
      case TinhDuyen -> "PhuThe";
      case SuNghiep -> "QuanLoc";
      case TaiLoc -> "TaiBach";
      case SucKhoe -> "TatAch";
      case GiaDao -> "PhuMau";
      case VanNam -> "Menh";
    };
  }

  /** P, its opposite palace and its two trines, by chart-svc branch. */
  static Set<String> tamPhuong(Chart chart, Palace p) {
    int i = BRANCHES.indexOf(p.branch());
    Set<String> out = new java.util.LinkedHashSet<>();
    for (int step : new int[] {0, 6, 4, 8}) {
      String branch = BRANCHES.get(Math.floorMod(i + step, 12));
      chart.palaces().stream()
          .filter(x -> x.branch().equals(branch))
          .findFirst()
          .ifPresent(x -> out.add(x.key()));
    }
    return out;
  }

  private static void loveStars(
      Chart chart, FlowLayer layer, Palace luuNien, Palace p, Set<String> tp, List<Reason> all) {
    int love = 0;
    for (Palace x : chart.palaces()) {
      boolean activated = x.key().equals(luuNien.key()) || tp.contains(x.key());
      for (var adj : x.adjective()) {
        String vi = LOVE_STARS.get(adj.key());
        if (vi != null && activated && love < LOVE_STARS_CAP) {
          love++;
          all.add(new Reason("love_star", 1, vi + " ở " + where(chart, x, luuNien, p), adj.key()));
        }
        String lonely = LONELY_STARS.get(adj.key());
        if (lonely != null && (x.key().equals(luuNien.key()) || x.key().equals(p.key()))) {
          all.add(
              new Reason(
                  "lonely_star", -1, lonely + " ở " + where(chart, x, luuNien, p), adj.key()));
        }
      }
    }
    for (FlowLayer.FlowStar s : layer.stars()) {
      String vi = LOVE_STARS.get(s.star());
      boolean activated = s.palaceKey().equals(luuNien.key()) || tp.contains(s.palaceKey());
      if (vi != null && activated && love < LOVE_STARS_CAP) {
        love++;
        Palace x = chart.palace(s.palaceKey());
        all.add(
            new Reason(
                "love_star", 1, "lưu " + vi + " ở " + where(chart, x, luuNien, p), s.star()));
      }
    }
  }

  /** {@code cung X} plus how it relates to the year and the topic. */
  private static String where(Chart chart, Palace x, Palace luuNien, Palace p) {
    if (x.key().equals(luuNien.key()) && !x.key().equals(p.key())) {
      return "cung " + x.nameVi() + ", lưu niên của năm";
    }
    return x.key().equals(p.key()) ? "cung " + x.nameVi() : relation(chart, x, p);
  }

  /** {@code cung Quan Lộc, đối cung của Phu Thê} or {@code ..., tam hợp với Phu Thê}. */
  static String relation(Chart chart, Palace x, Palace p) {
    int d = Math.floorMod(BRANCHES.indexOf(x.branch()) - BRANCHES.indexOf(p.branch()), 12);
    String rel = d == 6 ? "đối cung của " : "tam hợp với ";
    return "cung " + x.nameVi() + ", " + rel + p.nameVi();
  }

  private static String code(String mutagen, String where) {
    return mutagen.toLowerCase(Locale.ROOT) + "_" + where;
  }

  private static Optional<Palace> decadeAt(Chart chart, int year) {
    int age = year - chart.lunarBirthYear() + 1;
    return chart.palaces().stream().filter(x -> x.decade().contains(age)).findFirst();
  }

  static List<StarPlacement> starsOf(Palace p) {
    List<StarPlacement> out = new ArrayList<>(p.major());
    out.addAll(p.minor());
    return out;
  }

  private static Optional<Palace> starPalace(Chart chart, String starKey) {
    return chart.palaces().stream()
        .filter(x -> starsOf(x).stream().anyMatch(s -> s.key().equals(starKey)))
        .findFirst();
  }

  private static String starName(Chart chart, String starKey) {
    return chart.palaces().stream()
        .flatMap(x -> starsOf(x).stream())
        .filter(s -> s.key().equals(starKey))
        .map(StarPlacement::nameVi)
        .findFirst()
        .orElse(starKey);
  }
}
