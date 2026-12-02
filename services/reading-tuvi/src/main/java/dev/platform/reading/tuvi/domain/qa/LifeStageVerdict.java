package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.StarPlacement;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Reason;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The computed verdict of one topic over the three life stages (tiền, trung, hậu vận), from the
 * natal chart only: the yearly point table (spec {@code 2026-11-29-qa-yearly-verdict-design.md} §9)
 * with the đại hạn in the place of the lưu niên. Pure; the knowledge base only words it.
 *
 * <p>P is the topic's palace (Mệnh for Vận năm), TP its tam phương. Every stage: natal Hóa Lộc in P
 * +2, in the rest of TP +1; Hóa Quyền or Khoa in P +1; Hóa Kỵ in P −2, in the rest of TP −1; for
 * tình duyên Hồng Loan, Thiên Hỷ, Đào Hoa in TP +1 each (at most +2) and Cô Thần, Quả Tú in P −1.
 * Triệt on P −1 in tiền vận only, Tuần on P −1 in trung and hậu vận only (the saying "Triệt đáo
 * tiền vận, Tuần đáo hậu vận", oral tradition, approved by the owner 2026-11-29). Each đại hạn of
 * the stage: on P itself +1; on a TP palace with natal Hóa Lộc +1, with Hóa Kỵ −1. The main stars
 * of P move each stage by the approved {@link MainStarStages} table, at most ±{@value
 * MainStarStages#CAP} together. Levels as for the year.
 */
public final class LifeStageVerdict {

  /** At most this many reasons are stated per stage, the strongest first. */
  public static final int MAX_REASONS = 2;

  /** Đại hạn starting after this age are past a reading's span. */
  private static final int LAST_DECADE_FROM = 82;

  private static final int LOVE_STARS_CAP = 2;

  /** Every {@link Reason#code()} a stage can carry. */
  public static final List<String> REASON_CODES =
      List.of(
          "loc_on_topic",
          "quyen_on_topic",
          "khoa_on_topic",
          "ky_on_topic",
          "loc_on_tam_phuong",
          "ky_on_tam_phuong",
          "decade_on_topic",
          "decade_loc",
          "decade_ky",
          "tuan_on_topic",
          "triet_on_topic",
          "love_star",
          "lonely_star",
          "main_star_stage",
          "none");

  private LifeStageVerdict() {}

  /**
   * The three stages by the midpoint of each đại hạn: before 31, before 51, the rest. A reading
   * calls them tuổi trẻ, trung niên and về già (tiền, trung and hậu vận), never by their ages.
   */
  public enum Stage {
    TIEN_VAN("tuổi trẻ", "Tuổi trẻ"),
    TRUNG_VAN("trung niên", "Trung niên"),
    HAU_VAN("về già", "Về già");

    private final String wordVi;
    private final String labelVi;

    Stage(String wordVi, String labelVi) {
      this.wordVi = wordVi;
      this.labelVi = labelVi;
    }

    public String wordVi() {
      return wordVi;
    }

    public String labelVi() {
      return labelVi;
    }

    public String wire() {
      return name().toLowerCase(Locale.ROOT);
    }

    static Stage of(Palace.Decade d) {
      double mid = (d.from() + d.to()) / 2.0;
      if (mid < 31) {
        return TIEN_VAN;
      }
      return mid < 51 ? TRUNG_VAN : HAU_VAN;
    }
  }

  /** One stage of {@code topic}: nominal ages {@code fromAge..toAge}, inclusive. */
  public record StageVerdict(
      QaTopic topic,
      Stage stage,
      int fromAge,
      int toAge,
      Level level,
      int score,
      List<Reason> reasons,
      List<Reason> facts) {
    /**
     * {@code reasons}: the at most {@value MAX_REASONS} stated; {@code facts}: every scored one.
     */
    public StageVerdict {
      reasons = List.copyOf(reasons);
      facts = List.copyOf(facts);
    }
  }

  /** Tiền, trung and hậu vận of {@code topic}, in that order. */
  public static List<StageVerdict> of(Chart chart, QaTopic topic) {
    Palace p = chart.palace(YearlyVerdict.mainPalace(topic));
    Set<String> tp = YearlyVerdict.tamPhuong(chart, p);
    List<Reason> base = base(chart, topic, p, tp);
    List<StageVerdict> out = new ArrayList<>();
    for (Stage stage : Stage.values()) {
      List<Palace> decades =
          chart.palaces().stream()
              .filter(x -> x.decade().from() <= LAST_DECADE_FROM)
              .filter(x -> Stage.of(x.decade()) == stage)
              .sorted(Comparator.comparingInt(x -> x.decade().from()))
              .toList();
      if (decades.isEmpty()) {
        continue;
      }
      // stage-specific facts first: on equal weight they say what sets the stage apart
      List<Reason> all = new ArrayList<>();
      for (Palace d : decades) {
        all.addAll(decade(chart, d, p, tp, stage));
      }
      if (stage == Stage.TIEN_VAN && chart.inTriet(p)) {
        all.add(
            new Reason(
                "triet_on_topic", -1, "cung " + p.nameVi() + " gặp Triệt, nặng ở tuổi trẻ", ""));
      }
      if (stage != Stage.TIEN_VAN && chart.inTuan(p)) {
        all.add(
            new Reason(
                "tuan_on_topic", -1, "cung " + p.nameVi() + " gặp Tuần, nặng từ trung niên", ""));
      }
      List<Reason> stars = mainStars(p, stage);
      int starPoints = stars.stream().mapToInt(Reason::points).sum();
      all.addAll(stars);
      all.addAll(base);
      // main stars together move a stage by at most the cap
      int score =
          all.stream().mapToInt(Reason::points).sum()
              - starPoints
              + Math.max(-MainStarStages.CAP, Math.min(MainStarStages.CAP, starPoints));
      List<Reason> facts =
          all.stream()
              .filter(r -> r.points() != 0)
              .sorted(Comparator.comparingInt((Reason r) -> -Math.abs(r.points())))
              .toList();
      List<Reason> reasons = facts.stream().limit(MAX_REASONS).toList();
      if (reasons.isEmpty()) {
        reasons =
            List.of(
                new Reason(
                    "none",
                    0,
                    stage.wordVi()
                        + " không có sao Hóa nào tác động vào cung "
                        + p.nameVi()
                        + " và tam phương của cung ấy",
                    ""));
      }
      out.add(
          new StageVerdict(
              topic,
              stage,
              decades.getFirst().decade().from(),
              decades.getLast().decade().to(),
              Level.of(score),
              score,
              reasons,
              facts));
    }
    return out;
  }

  /** The main stars of {@code p} that the approved table moves in {@code stage}. */
  private static List<Reason> mainStars(Palace p, Stage stage) {
    List<Reason> out = new ArrayList<>();
    for (StarPlacement s : p.major()) {
      MainStarStages.row(s, p.key())
          .filter(row -> row.points(stage) != 0)
          .ifPresent(
              row ->
                  out.add(
                      new Reason(
                          "main_star_stage",
                          row.points(stage),
                          MainStarStages.fact(s, p.nameVi(), row),
                          s.key())));
    }
    return out;
  }

  /** The natal facts that hold in every stage. */
  private static List<Reason> base(Chart chart, QaTopic topic, Palace p, Set<String> tp) {
    List<Reason> out = new ArrayList<>();
    for (Palace x : chart.palaces()) {
      boolean onP = x.key().equals(p.key());
      if (!tp.contains(x.key())) {
        continue;
      }
      for (StarPlacement s : YearlyVerdict.starsOf(x)) {
        if (s.mutagen() == null) {
          continue;
        }
        String hoa =
            s.nameVi() + " Hóa " + YearlyVerdict.MUTAGEN_VI.getOrDefault(s.mutagen(), s.mutagen());
        int pts =
            switch (s.mutagen()) {
              case "Loc" -> onP ? 2 : 1;
              case "Ky" -> onP ? -2 : -1;
              case "Quyen", "Khoa" -> onP ? 1 : 0;
              default -> 0;
            };
        if (pts == 0) {
          continue;
        }
        String code = s.mutagen().toLowerCase(Locale.ROOT) + (onP ? "_on_topic" : "_on_tam_phuong");
        String where = onP ? "cung " + p.nameVi() : YearlyVerdict.relation(chart, x, p);
        out.add(new Reason(code, pts, hoa + " ở " + where, ""));
      }
    }
    if (topic == QaTopic.TinhDuyen) {
      int love = 0;
      for (Palace x : chart.palaces()) {
        for (StarPlacement adj : x.adjective()) {
          String vi = YearlyVerdict.LOVE_STARS.get(adj.key());
          if (vi != null && tp.contains(x.key()) && love < LOVE_STARS_CAP) {
            love++;
            String where =
                x.key().equals(p.key())
                    ? "cung " + p.nameVi()
                    : YearlyVerdict.relation(chart, x, p);
            out.add(new Reason("love_star", 1, vi + " ở " + where, adj.key()));
          }
          String lonely = YearlyVerdict.LONELY_STARS.get(adj.key());
          if (lonely != null && x.key().equals(p.key())) {
            out.add(new Reason("lonely_star", -1, lonely + " ở cung " + p.nameVi(), adj.key()));
          }
        }
      }
    }
    return out;
  }

  /** The facts of one đại hạn {@code d} of {@code stage} for the topic palace {@code p}. */
  private static List<Reason> decade(Chart chart, Palace d, Palace p, Set<String> tp, Stage stage) {
    List<Reason> out = new ArrayList<>();
    // the stage, never the age span: a reading speaks of life stages, not of ten-year windows
    String span = "đại hạn lúc " + stage.wordVi();
    if (d.key().equals(p.key())) {
      out.add(new Reason("decade_on_topic", 1, span + " đi vào đúng cung " + p.nameVi(), ""));
    }
    if (!tp.contains(d.key())) {
      return out;
    }
    for (StarPlacement s : YearlyVerdict.starsOf(d)) {
      if ("Loc".equals(s.mutagen())) {
        out.add(
            new Reason(
                "decade_loc",
                1,
                span + " đi qua cung " + d.nameVi() + " có " + s.nameVi() + " Hóa Lộc",
                ""));
      } else if ("Ky".equals(s.mutagen())) {
        out.add(
            new Reason(
                "decade_ky",
                -1,
                span + " đi qua cung " + d.nameVi() + " có " + s.nameVi() + " Hóa Kỵ",
                ""));
      }
    }
    return out;
  }
}
