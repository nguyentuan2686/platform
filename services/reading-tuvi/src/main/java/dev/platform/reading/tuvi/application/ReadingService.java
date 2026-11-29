package dev.platform.reading.tuvi.application;

import dev.platform.reading.tuvi.application.phrasing.Phrased;
import dev.platform.reading.tuvi.application.phrasing.PhrasingItem;
import dev.platform.reading.tuvi.application.phrasing.PhrasingPort;
import dev.platform.reading.tuvi.domain.Area;
import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.Level;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.ReadingPlan;
import dev.platform.reading.tuvi.domain.StarPlacement;
import dev.platform.reading.tuvi.domain.TodayScorer;
import dev.platform.reading.tuvi.domain.qa.Trajectory;
import dev.platform.reading.tuvi.domain.qa.TrajectoryTemplate;
import dev.platform.reading.tuvi.domain.verdict.SentenceDedup;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Renders readings from the chart service's facts and the knowledge base. Nothing is invented: the
 * only model use is wording the computed life conclusions ({@link PhrasingPort}), which falls back
 * to the knowledge base's template.
 */
public class ReadingService implements BasicReadingUseCase, TodayUseCase {

  /**
   * Version of the rendered shape; part of the cache key. Bump it on ANY change to {@link
   * ReadingPlan}, {@link TemplateRenderer} or the section/line shape, so stale cached readings are
   * not served. 2: consecutive {@code missing} lines collapse into one. 3: no greeting or closing
   * section; topic palaces open with their life-stage conclusions. 4: the generic palace
   * introduction stays first, before those conclusions. 5: one life conclusion per topic palace
   * (trend, stages merged by level), no sentence twice in a reading. 6: a whole-life sentence gives
   * only a fact every stage holds. 7: main stars move the stage scores (MainStarStages).
   */
  public static final int RENDER_VERSION = 7;

  private static final Logger LOG = LoggerFactory.getLogger(ReadingService.class);

  static final String CHARACTER = "LaoThienCo";
  static final String LANG = "vi";
  private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

  private static final Map<Area, String> LABELS =
      Map.of(
          Area.CongViec, "Công việc",
          Area.DiLai, "Đi lại",
          Area.TienBac, "Tiền bạc",
          Area.SucKhoe, "Sức khỏe");

  private final ChartPort charts;
  private final KnowledgePort knowledge;
  private final ReadingCachePort cache;
  private final int renderVersion;
  private final PhrasingPort phrasing;

  public ReadingService(ChartPort charts, KnowledgePort knowledge, ReadingCachePort cache) {
    this(charts, knowledge, cache, PhrasingPort.NONE);
  }

  public ReadingService(
      ChartPort charts, KnowledgePort knowledge, ReadingCachePort cache, PhrasingPort phrasing) {
    this(charts, knowledge, cache, RENDER_VERSION, phrasing);
  }

  ReadingService(
      ChartPort charts, KnowledgePort knowledge, ReadingCachePort cache, int renderVersion) {
    this(charts, knowledge, cache, renderVersion, PhrasingPort.NONE);
  }

  ReadingService(
      ChartPort charts,
      KnowledgePort knowledge,
      ReadingCachePort cache,
      int renderVersion,
      PhrasingPort phrasing) {
    this.charts = charts;
    this.knowledge = knowledge;
    this.cache = cache;
    this.renderVersion = renderVersion;
    this.phrasing = phrasing;
  }

  @Override
  public BasicReading basic(Birth birth) {
    ChartResult result = charts.chart(birth);
    long version = knowledge.version();
    Optional<BasicReading> cached = cacheFind(result.chartHash(), version);
    if (cached.isPresent()) {
      return cached.get();
    }
    Render render = renderBasic(result, version);
    if (render.settled()) {
      cachePut(render.reading());
    }
    return render.reading();
  }

  // The cache is best-effort: a failure is logged (exception type only) and never fails a reading.
  private Optional<BasicReading> cacheFind(String chartHash, long version) {
    try {
      return cache.find(chartHash, version, renderVersion);
    } catch (RuntimeException e) {
      LOG.warn("Reading cache lookup failed: {}", e.getClass().getSimpleName());
      return Optional.empty();
    }
  }

  private void cachePut(BasicReading reading) {
    try {
      cache.put(reading, renderVersion);
    } catch (RuntimeException e) {
      LOG.warn("Reading cache store failed: {}", e.getClass().getSimpleName());
    }
  }

  @Override
  public TodayReading today(Birth birth, LocalDate date) {
    Chart chart = charts.chart(birth).chart();
    DailyResult day = charts.daily(birth, date);
    Map<Area, Level> levels = TodayScorer.score(chart, day.facts());

    Map<String, String> vars =
        Map.of(
            "date", DISPLAY_DATE.format(date),
            "lunar", day.lunar(),
            "canchi", day.dayCanChi());
    List<TodayReading.AreaLine> areas = new ArrayList<>();
    for (Area area : Area.values()) {
      Level level = levels.get(area);
      areas.add(
          new TodayReading.AreaLine(
              area,
              LABELS.get(area),
              level,
              renderFirst(List.of(KnowledgeKey.daily(area, level)), Map.of())));
    }
    return new TodayReading(
        date,
        day.lunar(),
        day.dayCanChi(),
        CHARACTER,
        renderFirst(List.of(KnowledgeKey.frame("today_opening")), vars),
        areas,
        renderFirst(List.of(KnowledgeKey.frame("today_closing")), Map.of()));
  }

  /** A rendered reading; {@code settled} false when no model was reachable (not cached). */
  private record Render(BasicReading reading, boolean settled) {}

  private Render renderBasic(ChartResult result, long version) {
    Chart chart = result.chart();
    List<ReadingPlan.Section> plan = ReadingPlan.basic(chart);
    Conclusions conclusions = conclusions(chart, plan);
    List<BasicReading.RenderedSection> sections = new ArrayList<>();
    // never the same sentence twice in one reading (the missing-frame line aside)
    Set<String> said = new HashSet<>();
    for (ReadingPlan.Section s : plan) {
      String title =
          s.titleFrame()
              .flatMap(frame -> find(KnowledgeKey.frame(frame)))
              .map(t -> TemplateRenderer.render(t, s.vars()))
              .orElse(null);
      // the generic palace introduction stays first (the web lifts it into its glossary), then
      // the one-sentence life conclusion, then the star lines
      Optional<String> conclusion = conclusions.line(s.id());
      List<String> lines = new ArrayList<>();
      boolean placed = conclusion.isEmpty();
      boolean previousMissing = false;
      for (ReadingPlan.Line line : s.lines()) {
        Rendered r = renderLine(line.lookupOrder(), line.vars());
        if (!(r.missing() && previousMissing)) {
          if (r.missing()) {
            lines.add(r.text());
          } else {
            add(lines, unsaid(r.text(), said));
          }
          previousMissing = r.missing();
        }
        if (line.intro() && !placed) {
          add(lines, unsaid(conclusion.get(), said));
          placed = true;
          previousMissing = false;
        }
      }
      if (!placed) {
        String text = unsaid(conclusion.get(), said);
        if (!text.isEmpty()) {
          lines.addFirst(text);
        }
      }
      sections.add(new BasicReading.RenderedSection(s.id(), title, lines));
    }
    return new Render(
        new BasicReading(CHARACTER, result.school(), result.chartHash(), version, sections),
        conclusions.settled());
  }

  private static void add(List<String> lines, String text) {
    if (!text.isEmpty()) {
      lines.add(text);
    }
  }

  private static String unsaid(String text, Set<String> said) {
    List<String> kept = SentenceDedup.lines(List.of(text), said);
    return kept.isEmpty() ? "" : kept.getFirst();
  }

  /** The life conclusion of each topic palace by section id, and whether it may be cached. */
  private record Conclusions(Map<String, String> lines, boolean settled) {
    Optional<String> line(String sectionId) {
      return Optional.ofNullable(lines.get(sectionId));
    }
  }

  /**
   * One sentence per topic palace from its computed life stages: the model's wording of the scores
   * and facts when it is accepted, else the template. A palace whose outcome clauses (frames {@code
   * lifestage_<topic>_<level>}) are not served gets none, never code-only words.
   */
  private Conclusions conclusions(Chart chart, List<ReadingPlan.Section> plan) {
    Map<String, String> drafts = new LinkedHashMap<>();
    List<PhrasingItem> items = new ArrayList<>();
    Set<String> names = names(chart);
    for (ReadingPlan.Section s : plan) {
      if (s.stages().isEmpty()) {
        continue;
      }
      Trajectory t = Trajectory.of(s.stages());
      String topic = t.topic().name().toLowerCase(Locale.ROOT);
      Optional<String> draft =
          TrajectoryTemplate.sentence(
              t,
              level ->
                  find(KnowledgeKey.frame("lifestage_" + topic + "_" + level.wire()))
                      .map(x -> TemplateRenderer.render(x, Map.of())));
      if (draft.isEmpty()) {
        continue;
      }
      drafts.put(s.id(), draft.get());
      List<String> facts = t.factLines();
      String said = String.join(" ", facts) + " " + draft.get() + " " + s.vars().get("palace");
      Set<String> mustNot = new HashSet<>();
      for (String n : names) {
        if (!said.contains(n)) {
          mustNot.add(n);
        }
      }
      items.add(
          new PhrasingItem(
              s.id(),
              TrajectoryTemplate.subject(t.topic()),
              facts,
              draft.get(),
              t.levelWords(),
              mustNot));
    }
    if (items.isEmpty()) {
      return new Conclusions(Map.of(), true);
    }
    Phrased phrased = phrasing.phrase(items);
    Map<String, String> out = new LinkedHashMap<>();
    drafts.forEach((id, draft) -> out.put(id, phrased.texts().getOrDefault(id, draft)));
    return new Conclusions(out, phrased.settled());
  }

  /** Every palace and star name of the chart. */
  private static Set<String> names(Chart chart) {
    Set<String> out = new HashSet<>();
    for (Palace p : chart.palaces()) {
      out.add(p.nameVi());
      for (List<StarPlacement> stars : List.of(p.major(), p.minor(), p.adjective())) {
        stars.forEach(st -> out.add(st.nameVi()));
      }
    }
    return out;
  }

  /** First key with a knowledge record wins; none found renders the {@code missing} frame. */
  private String renderFirst(List<KnowledgeKey> lookupOrder, Map<String, String> vars) {
    return renderLine(lookupOrder, vars).text();
  }

  private Rendered renderLine(List<KnowledgeKey> lookupOrder, Map<String, String> vars) {
    for (KnowledgeKey key : lookupOrder) {
      Optional<String> text = find(key);
      if (text.isPresent()) {
        return new Rendered(TemplateRenderer.render(text.get(), vars), false);
      }
    }
    return new Rendered(
        find(KnowledgeKey.frame("missing"))
            .map(t -> TemplateRenderer.render(t, Map.of()))
            .orElse(""),
        true);
  }

  private record Rendered(String text, boolean missing) {}

  private Optional<String> find(KnowledgeKey key) {
    return knowledge.find(key, LANG);
  }
}
