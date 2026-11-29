package dev.platform.reading.tuvi.domain.trait;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.StarPlacement;
import dev.platform.reading.tuvi.domain.number.NapAm;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The scored personality summary of Mệnh (spec reading-traits §1–2): every chart fact adds the
 * owner-approved points of its tags; opposing tags cancel; the top two strengths and the top
 * weakness with at least {@link #MIN_SCORE} points are kept, with at most {@link #MAX_REASONS}
 * reasons naming the facts behind them. Pure: no wording beyond the facts themselves.
 */
public final class TraitSummary {

  public static final int MIN_SCORE = 2;
  public static final int MAX_STRENGTHS = 2;
  public static final int MAX_REASONS = 3;

  /** Kind of chart fact; the declaration order is the tie-break priority. */
  public enum Source {
    MENH_STAR,
    TUHOA,
    NAPAM,
    BORROWED,
    THAN,
    MARK
  }

  /** One fact's points for one tag. */
  public record Contribution(TraitTag tag, Source source, String factVi, int points) {}

  /** A chart fact behind the chosen tags, with the points it gave them. */
  public record Reason(Source source, int points, String factVi) {}

  /**
   * The traits to say and their 1–3 reasons. {@code lead} is the nạp âm's leading trait (always
   * said); a strength lead is also {@code strengths.get(0)}. {@code contrast} is a star trait
   * opposite to the lead, said as "bề ngoài … nhưng trong lòng …".
   */
  public record Summary(
      List<TraitTag> strengths,
      Optional<TraitTag> weakness,
      Optional<TraitTag> lead,
      Optional<TraitTag> contrast,
      List<Reason> reasons) {

    public Summary {
      strengths = List.copyOf(strengths);
      reasons = List.copyOf(reasons);
    }
  }

  private static final Map<String, String> BRIGHTNESS_VI =
      Map.of("Mieu", "miếu", "Vuong", "vượng", "Dac", "đắc địa", "Binh", "bình hòa", "Ham", "hãm");

  private static final Map<String, String> MUTAGEN_VI =
      Map.of("Loc", "Lộc", "Quyen", "Quyền", "Khoa", "Khoa", "Ky", "Kỵ");

  private TraitSummary() {}

  public static Optional<Summary> of(Chart chart) {
    return choose(
        contributions(chart), Optional.of(TraitTable.napAmLead(NapAm.key(chart.lunarBirthYear()))));
  }

  /** Every fact's points per tag, before opposing tags cancel. */
  static List<Contribution> contributions(Chart chart) {
    List<Contribution> out = new ArrayList<>();
    Palace menh = chart.palace("Menh");
    boolean thanCuMenh = "Menh".equals(chart.thanPalace());
    boolean tuan = chart.inTuan(menh);
    boolean triet = chart.inTriet(menh);
    int mute = tuan || triet ? 1 : 0;

    int year = chart.lunarBirthYear();
    String napAmFact = "mệnh " + NapAm.name(year) + " (" + NapAm.image(year) + ")";
    add(out, TraitTable.napAm(NapAm.key(year)), Source.NAPAM, napAmFact, TraitTable.NAPAM, 0, 0);

    if (!menh.major().isEmpty()) {
      for (StarPlacement s : menh.major()) {
        String b = s.brightness() == null ? null : BRIGHTNESS_VI.get(s.brightness());
        String fact = s.nameVi() + (b == null ? "" : " " + b) + " ở Mệnh";
        int bonus = (thanCuMenh ? 1 : 0) - mute;
        addStar(out, s, Source.MENH_STAR, fact, TraitTable.MENH_STAR, bonus);
      }
    } else {
      List<StarPlacement> borrowed = chart.palace("ThienDi").major();
      String fact =
          borrowed.isEmpty()
              ? "Mệnh và Thiên Di đều không chính tinh"
              : "Mệnh không chính tinh, mượn "
                  + String.join(", ", borrowed.stream().map(StarPlacement::nameVi).toList())
                  + " ở Thiên Di";
      for (StarPlacement s : borrowed) {
        addStar(out, s, Source.BORROWED, fact, TraitTable.BORROWED, -mute);
      }
      out.add(
          new Contribution(
              TraitTag.LINH_HOAT, Source.BORROWED, fact, TraitTable.BORROWED_LINH_HOAT));
    }

    if (!thanCuMenh) {
      Palace than = chart.palace(chart.thanPalace());
      if (!than.major().isEmpty()) {
        String fact =
            "Thân cư "
                + than.nameVi()
                + " có "
                + String.join(", ", than.major().stream().map(StarPlacement::nameVi).toList());
        for (StarPlacement s : than.major()) {
          add(out, TraitTable.star(s.key()), Source.THAN, fact, TraitTable.THAN, 0, 0);
        }
      }
    }

    List<StarPlacement> menhStars = new ArrayList<>(menh.major());
    menhStars.addAll(menh.minor());
    for (StarPlacement s : menhStars) {
      Map<TraitTag, Integer> points =
          s.mutagen() == null ? null : TraitTable.MUTAGEN.get(s.mutagen());
      if (points != null) {
        String fact = "Mệnh có Hóa " + MUTAGEN_VI.get(s.mutagen());
        points.forEach((tag, p) -> out.add(new Contribution(tag, Source.TUHOA, fact, p)));
      }
    }

    if (mute == 1) {
      String fact =
          tuan && triet ? "Mệnh gặp Tuần và Triệt" : tuan ? "Mệnh gặp Tuần" : "Mệnh gặp Triệt";
      out.add(new Contribution(TraitTag.CHIN_MUON, Source.MARK, fact, TraitTable.MARK_CHIN_MUON));
    }
    return out;
  }

  private static void addStar(
      List<Contribution> out,
      StarPlacement s,
      Source source,
      String fact,
      int base,
      int strengthBonus) {
    TraitTable.Traits t = TraitTable.star(s.key());
    add(
        out,
        t,
        source,
        fact,
        base,
        TraitTable.brightnessDelta(s.brightness(), true) + strengthBonus,
        TraitTable.brightnessDelta(s.brightness(), false));
  }

  private static void add(
      List<Contribution> out,
      TraitTable.Traits t,
      Source source,
      String fact,
      int base,
      int strengthDelta,
      int weaknessDelta) {
    for (TraitTag s : t.strengths()) {
      out.add(new Contribution(s, source, fact, base + strengthDelta));
    }
    out.add(new Contribution(t.weakness(), source, fact, base + weaknessDelta));
  }

  /**
   * Keeps the nạp âm's {@code lead} trait whatever its score (owner decision 2026-11-29). A star
   * trait opposite to it with at least {@link #MIN_SCORE} points becomes the {@code contrast} ("bề
   * ngoài … nhưng trong lòng …") instead of cancelling it; other opposing tags cancel. Then:
   *
   * <ul>
   *   <li>a contrast: at most one more strength, no weakness (the pair already holds one);
   *   <li>a strength lead: the lead plus the top strength, and the top weakness;
   *   <li>a weakness lead: the top two strengths and the top other weakness;
   *   <li>no lead: the top two strengths and the top weakness.
   * </ul>
   */
  static Optional<Summary> choose(List<Contribution> contributions, Optional<TraitTag> lead) {
    Map<TraitTag, Integer> score = new EnumMap<>(TraitTag.class);
    Map<TraitTag, Source> best = new EnumMap<>(TraitTag.class);
    for (Contribution c : contributions) {
      score.merge(c.tag(), c.points(), Integer::sum);
      best.merge(c.tag(), c.source(), (a, b) -> a.ordinal() <= b.ordinal() ? a : b);
    }
    Optional<TraitTag> opposite = lead.flatMap(TraitTag::opposite);
    Optional<TraitTag> contrast =
        opposite.filter(
            o ->
                contributions.stream()
                        .filter(c -> c.tag() == o && c.source() != Source.NAPAM)
                        .mapToInt(Contribution::points)
                        .sum()
                    >= MIN_SCORE);
    Map<TraitTag, Integer> net = new EnumMap<>(TraitTag.class);
    score.forEach(
        (tag, s) -> {
          if (lead.equals(Optional.of(tag)) || opposite.equals(Optional.of(tag))) {
            return; // the lead and its opposite are placed apart, never cancelled
          }
          int other = tag.opposite().map(o -> Math.max(0, score.getOrDefault(o, 0))).orElse(0);
          if (s > 0 && s > other) {
            net.put(tag, s - other);
          }
        });
    Comparator<TraitTag> rank =
        Comparator.<TraitTag>comparingInt(t -> -net.get(t))
            .thenComparingInt(t -> best.get(t).ordinal())
            .thenComparingInt(Enum::ordinal);
    List<TraitTag> qualified =
        net.keySet().stream().filter(t -> net.get(t) >= MIN_SCORE).sorted(rank).toList();
    List<TraitTag> otherStrengths = qualified.stream().filter(TraitTag::strength).toList();
    Optional<TraitTag> topWeakness = qualified.stream().filter(t -> !t.strength()).findFirst();
    List<TraitTag> strengths = new ArrayList<>();
    Optional<TraitTag> weakness;
    if (contrast.isPresent()) {
      otherStrengths.stream().limit(1).forEach(strengths::add);
      weakness = Optional.empty();
    } else if (lead.isPresent() && lead.get().strength()) {
      strengths.add(lead.get());
      otherStrengths.stream().limit(MAX_STRENGTHS - 1).forEach(strengths::add);
      weakness = topWeakness;
    } else {
      otherStrengths.stream().limit(MAX_STRENGTHS).forEach(strengths::add);
      weakness = topWeakness;
    }
    if (lead.isEmpty() && strengths.isEmpty() && weakness.isEmpty()) {
      return Optional.empty();
    }
    List<TraitTag> chosen = new ArrayList<>(strengths);
    weakness.ifPresent(chosen::add);
    lead.ifPresent(chosen::add);
    contrast.ifPresent(chosen::add);
    return Optional.of(
        new Summary(strengths, weakness, lead, contrast, reasons(contributions, chosen)));
  }

  /** The facts behind the chosen tags, strongest first, at most 3, the nạp âm always among them. */
  private static List<Reason> reasons(List<Contribution> contributions, List<TraitTag> chosen) {
    Map<String, Reason> byFact = new LinkedHashMap<>();
    for (Contribution c : contributions) {
      if (chosen.contains(c.tag()) && c.points() > 0) {
        byFact.merge(
            c.factVi(),
            new Reason(c.source(), c.points(), c.factVi()),
            (a, b) -> new Reason(a.source(), a.points() + b.points(), a.factVi()));
      }
    }
    List<Reason> ranked =
        byFact.values().stream()
            .sorted(
                Comparator.comparingInt((Reason r) -> -r.points())
                    .thenComparingInt(r -> r.source().ordinal()))
            .toList();
    List<Reason> out = new ArrayList<>(ranked.stream().limit(MAX_REASONS).toList());
    Optional<Reason> napAm = ranked.stream().filter(r -> r.source() == Source.NAPAM).findFirst();
    if (napAm.isPresent() && !out.contains(napAm.get())) {
      out.set(out.size() - 1, napAm.get());
    }
    return out;
  }

  /** "a", "a và b", "a, b và c". */
  public static String joinVi(List<String> parts) {
    if (parts.size() <= 1) {
      return parts.isEmpty() ? "" : parts.get(0);
    }
    return String.join(", ", parts.subList(0, parts.size() - 1))
        + " và "
        + parts.get(parts.size() - 1);
  }
}
