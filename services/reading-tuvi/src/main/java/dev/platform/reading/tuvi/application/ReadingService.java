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
import dev.platform.reading.tuvi.domain.trait.TraitSummary;
import dev.platform.reading.tuvi.domain.trait.TraitTag;
import dev.platform.reading.tuvi.domain.verdict.SentenceDedup;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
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
   * only a fact every stage holds. 7: main stars move the stage scores (MainStarStages). 8: Mệnh
   * opens with the scored personality summary, its reasons and the nạp âm line. 9: life stages
   * named tuổi trẻ, trung niên, về già (no ages), "có thể gặp hạn" nhẹ, trung bình or nặng, and the
   * approved way past a heavy hạn.
   */
  public static final int RENDER_VERSION = 9;

  /** Phrasing id prefix of a section's personality summary ({@code traits_menh}). */
  static final String TRAITS_PREFIX = "traits_";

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
      // Mệnh: the personality summary, its reasons and the nạp âm line come before that conclusion
      List<String> afterIntro = new ArrayList<>(conclusions.leads(s.id()));
      s.napAm()
          .flatMap(this::find)
          .map(t -> TemplateRenderer.render(t, Map.of()))
          .ifPresent(afterIntro::add);
      conclusions.line(s.id()).ifPresent(afterIntro::add);
      List<String> lines = new ArrayList<>();
      boolean placed = afterIntro.isEmpty();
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
          afterIntro.forEach(x -> add(lines, unsaid(x, said)));
          placed = true;
          previousMissing = false;
        }
      }
      if (!placed) {
        List<String> first = new ArrayList<>();
        afterIntro.forEach(x -> add(first, unsaid(x, said)));
        lines.addAll(0, first);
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
  private record Conclusions(
      Map<String, String> lines, Map<String, List<String>> leads, boolean settled) {
    Optional<String> line(String sectionId) {
      return Optional.ofNullable(lines.get(sectionId));
    }

    /** Lines a section opens with before its life conclusion (Mệnh: the personality summary). */
    List<String> leads(String sectionId) {
      return leads.getOrDefault(sectionId, List.of());
    }
  }

  /**
   * One sentence per topic palace from its computed life stages: the model's wording of the scores
   * and facts when it is accepted, else the template. A palace whose outcome clauses (frames {@code
   * lifestage_<topic>_<level>}) are not served gets none, never code-only words. A stage that may
   * meet a heavy hạn adds the topic's approved way past it (frame {@code
   * lifestage_<topic>_vuot_han}) after the conclusion, when served.
   */
  private Conclusions conclusions(Chart chart, List<ReadingPlan.Section> plan) {
    Map<String, String> drafts = new LinkedHashMap<>();
    Map<String, String> overcome = new HashMap<>();
    List<PhrasingItem> items = new ArrayList<>();
    Set<String> names = names(chart);
    // the personality summary: its draft is the trait template, its "vì" line stays the template
    Map<String, String> because = new LinkedHashMap<>();
    for (ReadingPlan.Section s : plan) {
      if (s.traits().isEmpty()) {
        continue;
      }
      TraitSummary.Summary t = s.traits().get();
      List<String> worded = traitLines(t);
      if (worded.isEmpty()) {
        continue;
      }
      String id = TRAITS_PREFIX + s.id();
      drafts.put(id, worded.get(0));
      because.put(s.id(), worded.get(1));
      List<String> facts = traitFacts(t);
      items.add(
          new PhrasingItem(
              id,
              "tính cách",
              facts,
              worded.get(0),
              mustSay(t),
              notNamed(names, String.join(" ", facts) + " " + worded.get(0))));
    }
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
      // a heavy hạn closes with the approved way past it, after the wording, never inside it
      TrajectoryTemplate.overcome(
              t,
              x ->
                  find(KnowledgeKey.frame("lifestage_" + topic + "_vuot_han"))
                      .map(f -> TemplateRenderer.render(f, Map.of())))
          .ifPresent(o -> overcome.put(s.id(), o));
      List<String> facts = t.factLines();
      String said = String.join(" ", facts) + " " + draft.get() + " " + s.vars().get("palace");
      Set<String> mustNot = new HashSet<>(t.mustNotSay());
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
              t.mustSay(),
              mustNot));
    }
    if (items.isEmpty()) {
      return new Conclusions(Map.of(), Map.of(), true);
    }
    Phrased phrased = phrasing.phrase(items);
    Map<String, String> out = new LinkedHashMap<>();
    Map<String, List<String>> leads = new HashMap<>();
    drafts.forEach(
        (id, draft) -> {
          String text = phrased.texts().getOrDefault(id, draft);
          if (id.startsWith(TRAITS_PREFIX)) {
            String section = id.substring(TRAITS_PREFIX.length());
            leads.put(section, List.of(text, because.get(section)));
          } else {
            out.put(id, overcome.containsKey(id) ? text + " " + overcome.get(id) : text);
          }
        });
    return new Conclusions(out, leads, phrased.settled());
  }

  /** The chart names a phrasing must not bring in: those absent from what it may say. */
  private static Set<String> notNamed(Set<String> names, String said) {
    Set<String> out = new HashSet<>();
    for (String n : names) {
      if (!said.contains(n)) {
        out.add(n);
      }
    }
    return out;
  }

  /**
   * The only things the model may say about the personality: each chosen tag's approved phrase (and
   * the weakness's advice) and the chart facts behind them.
   */
  private List<String> traitFacts(TraitSummary.Summary s) {
    List<String> facts = new ArrayList<>();
    s.lead()
        .ifPresent(
            l -> facts.add("nét chính của mệnh nạp âm, phải giữ: " + phrase("trait_" + l.key())));
    s.contrast()
        .ifPresent(o -> facts.add("bề ngoài (theo sao ở Mệnh): " + phrase("trait_" + o.key())));
    for (TraitTag t : s.strengths()) {
      facts.add("điểm mạnh: " + phrase("trait_" + t.key()));
    }
    s.weakness()
        .ifPresent(
            w ->
                facts.add(
                    "điểm yếu: "
                        + phrase("trait_" + w.key())
                        + "; lời khuyên: "
                        + phrase("trait_advice_" + w.key())));
    s.reasons().forEach(r -> facts.add("vì: " + r.factVi()));
    return facts;
  }

  /** The head of each chosen phrase ("quyết đoán" of "quyết đoán, dám làm"), kept verbatim. */
  private List<String> mustSay(TraitSummary.Summary s) {
    List<TraitTag> tags = new ArrayList<>(s.strengths());
    s.weakness().ifPresent(tags::add);
    s.lead().filter(l -> !tags.contains(l)).ifPresent(tags::add);
    s.contrast().ifPresent(tags::add);
    return tags.stream().map(t -> phrase("trait_" + t.key()).split(",")[0].strip()).toList();
  }

  private String phrase(String frame) {
    return find(KnowledgeKey.frame(frame)).orElse("");
  }

  /**
   * The summary sentence and its "vì" line, worded by the approved trait frames (the template
   * fallback of the scores-to-LLM convention). The nạp âm's leading trait is always said: as a
   * strength, as "dễ …" first, or in a "bề ngoài … nhưng trong lòng …" contrast with an opposite
   * star trait. Empty when no template fits or a needed frame is not served: a trait is never
   * worded by code alone.
   */
  List<String> traitLines(TraitSummary.Summary s) {
    Optional<TraitTag> lead = s.lead();
    boolean weakLead = lead.isPresent() && !lead.get().strength();
    List<TraitTag> st = s.strengths();
    Map<String, TraitTag> slots = new HashMap<>();
    TraitTag adviceFor;
    String template;
    if (s.contrast().isPresent()) {
      TraitTag outer = s.contrast().get();
      TraitTag inner = lead.orElseThrow();
      slots.put("o", outer);
      slots.put("i", inner);
      template = outer.strength() ? "trait_contrast_sw" : "trait_contrast_ws";
      template += st.isEmpty() ? "_only" : "";
      adviceFor = outer.strength() ? inner : outer;
    } else if (weakLead) {
      slots.put("lead", lead.get());
      s.weakness().ifPresent(w -> slots.put("w", w));
      if (st.isEmpty()) {
        template = s.weakness().isPresent() ? "trait_lead_w_only_w" : "trait_lead_w_only";
      } else {
        template = s.weakness().isPresent() ? "trait_lead_w" : "trait_lead_w_nowk";
      }
      adviceFor = lead.get();
    } else if (!st.isEmpty() && s.weakness().isPresent()) {
      slots.put("w", s.weakness().get());
      template = "trait_summary";
      adviceFor = s.weakness().get();
    } else if (!st.isEmpty() && (st.size() == 2 || lead.isPresent())) {
      template = "trait_summary_nowk";
      adviceFor = null;
    } else {
      return List.of();
    }
    List<String> needed = new ArrayList<>(List.of(template, "trait_because"));
    st.forEach(t -> needed.add("trait_" + t.key()));
    slots.values().forEach(t -> needed.add("trait_" + t.key()));
    if (adviceFor != null) {
      needed.add("trait_advice_" + adviceFor.key());
    }
    Map<String, String> text = new HashMap<>();
    for (String id : needed) {
      Optional<String> t = find(KnowledgeKey.frame(id));
      if (t.isEmpty()) {
        return List.of();
      }
      text.put(id, t.get());
    }
    Map<String, String> vars = new HashMap<>();
    // two strengths are joined as "a, lại b", the connective the approved templates were read with
    vars.put(
        "s", String.join(", lại ", st.stream().map(t -> text.get("trait_" + t.key())).toList()));
    slots.forEach((name, tag) -> vars.put(name, text.get("trait_" + tag.key())));
    if (adviceFor != null) {
      vars.put("advice", text.get("trait_advice_" + adviceFor.key()));
    }
    vars.put(
        "reasons",
        TraitSummary.joinVi(s.reasons().stream().map(TraitSummary.Reason::factVi).toList()));
    return List.of(
        TemplateRenderer.render(text.get(template), vars),
        TemplateRenderer.render(text.get("trait_because"), vars));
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
