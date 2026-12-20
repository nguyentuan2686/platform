package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.ReadingPlan;
import dev.platform.reading.tuvi.domain.StarPlacement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Selects the palaces for a topic and turns them into lookup chains and Vietnamese facts. */
public final class QaContextBuilder {

  private static final Map<String, String> BRIGHTNESS_VI =
      Map.of("Mieu", "Miếu", "Vuong", "Vượng", "Dac", "Đắc", "Binh", "Bình", "Ham", "Hãm");
  private static final Map<String, String> MUTAGEN_VI =
      Map.of("Loc", "Lộc", "Quyen", "Quyền", "Khoa", "Khoa", "Ky", "Kỵ");

  private QaContextBuilder() {}

  /**
   * Without timing intent and without a known current year: {@code thisYear}, the yearly layer of
   * today, counts only for {@link QaTopic#VanNam}.
   */
  public static QaContext build(
      Chart chart, Optional<FlowLayer> thisYear, QaTopic topic, String normalizedQuestion) {
    Map<Integer, FlowLayer> layers = new LinkedHashMap<>();
    thisYear.ifPresent(l -> layers.put(0, l));
    return build(chart, layers, topic, normalizedQuestion, TimingIntent.NONE, 0);
  }

  /**
   * {@code layers}: the yearly flow layer of each year in {@code intent.targetYears()}, or of the
   * current year for {@link QaTopic#VanNam} when no year is asked (other topics ignore it then). A
   * timing question also gets the {@code THỜI VẬN} lines, computed from {@code currentYear}
   * (Vietnam).
   */
  public static QaContext build(
      Chart chart,
      Map<Integer, FlowLayer> layers,
      QaTopic topic,
      String normalizedQuestion,
      TimingIntent intent,
      int currentYear) {
    boolean useLayers = topic == QaTopic.VanNam || intent.asksYears();
    Map<Integer, FlowLayer> used = useLayers ? layers : Map.of();
    Optional<String> firstPalace =
        topic == QaTopic.VanNam
            ? used.values().stream().findFirst().map(FlowLayer::palaceKey)
            : Optional.empty();
    List<String> keys = TopicPalaces.palaces(topic, normalizedQuestion, firstPalace);
    List<List<KnowledgeKey>> chains = new ArrayList<>();
    List<PalaceFact> facts = new ArrayList<>();
    List<List<List<KnowledgeKey>>> palaceChains = new ArrayList<>();
    for (String key : keys) {
      Palace p = chart.palace(key);
      List<List<KnowledgeKey>> own = new ArrayList<>();
      // Vận năm: the lưu niên palace is the year's focus, not its people; its passages describe
      // them ("cha mẹ đứng đắn" for Phụ Mẫu) and turned a year overview into a family reading
      // (prod 2026-12-11), so only its facts go in
      boolean flowOnly =
          topic == QaTopic.VanNam
              && !key.equals("Menh")
              && firstPalace.filter(key::equals).isPresent();
      if (!flowOnly) {
        ReadingPlan.palaceLines(chart, p).forEach(line -> own.add(line.lookupOrder()));
      }
      chains.addAll(own);
      palaceChains.add(List.copyOf(own));
      facts.add(
          new PalaceFact(
              p.nameVi(),
              p.major().stream().map(QaContextBuilder::renderStar).toList(),
              chart.inTuan(p),
              chart.inTriet(p),
              p.minor().stream()
                  .filter(s -> s.mutagen() != null)
                  .map(QaContextBuilder::renderStar)
                  .toList()));
    }
    List<String> topicKeys = topicKeys(keys);
    List<YearFact> years = new ArrayList<>();
    used.forEach(
        (year, layer) -> {
          YearFact y = yearFact(chart, layer, year, currentYear, topicKeys);
          // an asked year gets its computed verdict (spec qa-yearly-verdict)
          years.add(
              intent.asksYears() && year > 0
                  ? y.withVerdict(YearlyVerdict.of(chart, topic, year, layer), topic)
                  : y);
        });
    List<String> timing =
        new ArrayList<>(
            intent.timing()
                ? TimingLines.lines(chart, keys, currentYear, intent.longRange())
                : List.of());
    if (topic == QaTopic.VanNam) {
      used.forEach((year, layer) -> timing.add(areasLine(chart, layer, year)));
    }
    return new QaContext(
        List.copyOf(chains),
        List.copyOf(facts),
        years,
        currentYear,
        List.copyOf(timing),
        List.copyOf(palaceChains),
        intent.targetYears());
  }

  /** The life areas a year overview walks through, with the level each gets that year. */
  static final List<QaTopic> AREAS =
      List.of(QaTopic.SuNghiep, QaTopic.TaiLoc, QaTopic.TinhDuyen, QaTopic.SucKhoe, QaTopic.GiaDao);

  /**
   * {@code Năm 2027 từng mặt (kết luận tính sẵn): sự nghiệp thuận; tài lộc bình; ...}: a Vận năm
   * answer covers the year's areas at these levels instead of only the lưu niên palace.
   */
  static String areasLine(Chart chart, FlowLayer layer, int year) {
    List<String> parts = new ArrayList<>();
    for (QaTopic area : AREAS) {
      parts.add(area.labelVi() + " " + YearlyVerdict.of(chart, area, year, layer).level().wordVi());
    }
    return (year > 0 ? "Năm " + year : "Năm nay")
        + " từng mặt (kết luận tính sẵn): "
        + String.join("; ", parts)
        + ". Câu hỏi vận năm nói lần lượt các mặt này, giữ đúng mức; cung lưu niên là mặt"
        + " nổi bật của năm, không tả tính cách người ở cung đó.";
  }

  /** {@code Năm 2026 (năm nay)}, {@code Năm 2027 (năm sau)}, {@code Năm 2028}; year 0 = this. */
  public static String label(int year, int currentYear) {
    if (year == 0) {
      return "Năm nay";
    }
    if (year == currentYear) {
      return "Năm " + year + " (năm nay)";
    }
    if (year == currentYear + 1) {
      return "Năm " + year + " (năm sau)";
    }
    return "Năm " + year;
  }

  /** {@code "<nameVi> (<brightness>[, Hóa <x>])"}; parentheses are dropped when empty. */
  static String renderStar(StarPlacement s) {
    List<String> notes = new ArrayList<>();
    if (s.brightness() != null) {
      notes.add(BRIGHTNESS_VI.getOrDefault(s.brightness(), s.brightness()));
    }
    if (s.mutagen() != null) {
      notes.add("Hóa " + mutagenVi(s.mutagen()));
    }
    return notes.isEmpty() ? s.nameVi() : s.nameVi() + " (" + String.join(", ", notes) + ")";
  }

  /** The palaces that are the topic's own: Mệnh only when it is the only one. */
  private static List<String> topicKeys(List<String> keys) {
    List<String> own = keys.stream().filter(k -> !k.equals("Menh")).toList();
    return own.isEmpty() ? keys : own;
  }

  private static String mutagenVi(String mutagen) {
    return MUTAGEN_VI.getOrDefault(mutagen, mutagen);
  }

  private static YearFact yearFact(
      Chart chart, FlowLayer layer, int year, int currentYear, List<String> topicKeys) {
    String tuHoa =
        String.join(
            ", ",
            layer.mutagens().stream()
                .map(m -> starName(chart, m.star()) + " Hóa " + mutagenVi(m.mutagen()))
                .toList());
    List<YearFact.Hit> hits = new ArrayList<>();
    if (topicKeys.contains(layer.palaceKey())) {
      hits.add(new YearFact.Hit(chart.palace(layer.palaceKey()).nameVi(), "", "", null));
    }
    for (FlowLayer.Mutagen m : layer.mutagens()) {
      starPalace(chart, m.star())
          .filter(p -> topicKeys.contains(p.key()))
          .ifPresent(
              p ->
                  hits.add(
                      new YearFact.Hit(
                          p.nameVi(),
                          mutagenVi(m.mutagen()),
                          starName(chart, m.star()),
                          KnowledgeKey.palaceTuhoa(p.key(), m.mutagen()))));
    }
    String decade = year > 0 ? TimingLines.decadeAt(chart, year).orElse("") : "";
    return new YearFact(
        year,
        label(year, currentYear),
        chart.palace(layer.palaceKey()).nameVi(),
        tuHoa,
        decade,
        hits);
  }

  private static Optional<Palace> starPalace(Chart chart, String starKey) {
    for (Palace p : chart.palaces()) {
      for (List<StarPlacement> group : List.of(p.major(), p.minor())) {
        for (StarPlacement s : group) {
          if (s.key().equals(starKey)) {
            return Optional.of(p);
          }
        }
      }
    }
    return Optional.empty();
  }

  private static String starName(Chart chart, String starKey) {
    return starPalace(chart, starKey)
        .flatMap(
            p ->
                java.util.stream.Stream.concat(p.major().stream(), p.minor().stream())
                    .filter(s -> s.key().equals(starKey))
                    .findFirst())
        .map(StarPlacement::nameVi)
        .orElse(starKey);
  }
}
