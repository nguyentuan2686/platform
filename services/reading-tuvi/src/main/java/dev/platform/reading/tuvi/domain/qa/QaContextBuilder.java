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
      ReadingPlan.palaceLines(chart, p).forEach(line -> own.add(line.lookupOrder()));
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
    List<String> timing = intent.timing() ? TimingLines.lines(chart, keys, currentYear) : List.of();
    return new QaContext(
        List.copyOf(chains),
        List.copyOf(facts),
        years,
        currentYear,
        timing,
        List.copyOf(palaceChains),
        intent.targetYears());
  }

  /** {@code Năm 2026 (năm nay)}, {@code Năm 2027 (năm sau)}, {@code Năm 2028}; year 0 = this. */
  static String label(int year, int currentYear) {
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
