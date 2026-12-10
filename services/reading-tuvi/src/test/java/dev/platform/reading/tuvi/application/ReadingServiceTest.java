package dev.platform.reading.tuvi.application;

import static dev.platform.reading.tuvi.domain.trait.TraitTag.*;
import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.adapter.out.chart.ChartMapper;
import dev.platform.reading.tuvi.application.phrasing.Phrased;
import dev.platform.reading.tuvi.application.phrasing.PhrasingItem;
import dev.platform.reading.tuvi.domain.Area;
import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.DailyFacts;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.Level;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.StarPlacement;
import dev.platform.reading.tuvi.domain.TodayScorer;
import dev.platform.reading.tuvi.domain.number.NapAm;
import dev.platform.reading.tuvi.domain.trait.TraitSummary;
import dev.platform.reading.tuvi.domain.trait.TraitTag;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ReadingServiceTest {

  static final String MISSING = "MISSING-FRAME";
  static final Birth BIRTH = new Birth("1994-03-12T08:30", null, "male", null);

  final Map<String, String> store = new HashMap<>();
  final List<String> findCalls = new ArrayList<>();
  final Map<String, BasicReading> cache = new HashMap<>();
  int chartCalls;
  boolean failCache;
  long version = 1;
  Chart chart;

  final ChartPort charts =
      new ChartPort() {
        @Override
        public ChartResult chart(Birth birth) {
          chartCalls++;
          return new ChartResult(chart, "hash-1", "school-x");
        }

        @Override
        public DailyResult daily(Birth birth, LocalDate date) {
          FlowLayer layer = new FlowLayer("Menh", "Yin", "Jia", List.of());
          return new DailyResult(new DailyFacts(layer, layer, layer), "13/10", "Giáp Tý");
        }
      };

  final KnowledgePort knowledge =
      new KnowledgePort() {
        @Override
        public Optional<String> find(KnowledgeKey key, String lang) {
          findCalls.add(key.value());
          return Optional.ofNullable(store.get(key.value()));
        }

        @Override
        public long version() {
          return version;
        }
      };

  final ReadingCachePort cachePort =
      new ReadingCachePort() {
        @Override
        public Optional<BasicReading> find(
            String chartHash, long knowledgeVersion, int renderVersion) {
          if (failCache) {
            throw new IllegalStateException("boom");
          }
          return Optional.ofNullable(
              cache.get(chartHash + "/" + knowledgeVersion + "/" + renderVersion));
        }

        @Override
        public void put(BasicReading r, int renderVersion) {
          if (failCache) {
            throw new IllegalStateException("boom");
          }
          cache.put(r.chartHash() + "/" + r.knowledgeVersion() + "/" + renderVersion, r);
        }
      };

  final ReadingService service = new ReadingService(charts, knowledge, cachePort);

  @BeforeEach
  void setUp() throws IOException {
    try (InputStream in = getClass().getResourceAsStream("/chart-fixture.json")) {
      chart = ChartMapper.chart(JsonMapper.shared().readTree(in));
    }
    store.put("tuvi:frame=missing", MISSING);
  }

  @Test
  void empty_store_renders_every_section_with_the_missing_frame() {
    BasicReading r = service.basic(BIRTH);

    assertThat(r.sections()).hasSize(15);
    assertThat(r.sections().getLast().id()).isEqualTo("disclaimer");
    assertThat(r.sections()).allSatisfy(s -> assertThat(s.lines()).containsExactly(MISSING));
    assertThat(r.character()).isEqualTo("LaoThienCo");
    assertThat(r.school()).isEqualTo("school-x");
    assertThat(r.chartHash()).isEqualTo("hash-1");
    assertThat(r.knowledgeVersion()).isEqualTo(1);
  }

  @Test
  void exact_star_record_is_used_and_renders_placeholders() {
    store.put("tuvi:star=ThienTuong:palace=Menh:brightness=Dac", "Sao {star} tại cung {palace}.");

    BasicReading r = service.basic(BIRTH);

    assertThat(section(r, "menh").lines()).contains("Sao Thiên Tướng tại cung Mệnh.");
  }

  @Test
  void star_only_record_is_the_fallback() {
    store.put("tuvi:star=ThienTuong", "Thiên Tướng nói chung.");

    BasicReading r = service.basic(BIRTH);

    assertThat(section(r, "menh").lines()).contains("Thiên Tướng nói chung.");
  }

  @Test
  void more_specific_record_wins_over_the_fallback() {
    store.put("tuvi:star=ThienTuong", "general");
    store.put("tuvi:star=ThienTuong:palace=Menh", "in menh");

    assertThat(section(service.basic(BIRTH), "menh").lines()).contains("in menh");
  }

  @Test
  void titles_render_the_frame_with_section_vars_and_are_null_without_a_title_frame() {
    store.put("tuvi:frame=menh_title", "Cung Mệnh");
    store.put("tuvi:frame=palace_title", "Cung {palace}");

    BasicReading r = service.basic(BIRTH);

    assertThat(section(r, "menh").title()).isEqualTo("Cung Mệnh");
    assertThat(section(r, "PhuMau").title()).isEqualTo("Cung Phụ Mẫu");
    assertThat(section(r, "disclaimer").title()).isNull();
    assertThat(section(r, "than").title()).isNull(); // than_title frame not in the store
  }

  @Test
  void unknown_placeholder_renders_empty_and_no_brace_survives() {
    store.put("tuvi:frame=disclaimer", "Chào {nobody}con {oops và { lạc }");

    BasicReading r = service.basic(BIRTH);

    assertThat(section(r, "disclaimer").lines()).containsExactly("Chào con oops và  lạc ");
    assertThat(r.sections())
        .allSatisfy(s -> assertThat(String.join("", s.lines())).doesNotContain("{", "}"));
  }

  @Test
  void second_call_with_same_chart_and_version_is_a_cache_hit() {
    service.basic(BIRTH);
    int finds = findCalls.size();
    assertThat(finds).isPositive();

    BasicReading again = service.basic(BIRTH);

    assertThat(chartCalls).isEqualTo(2);
    assertThat(findCalls).hasSize(finds);
    assertThat(again.sections()).hasSize(15);
  }

  @Test
  void a_new_knowledge_version_misses_the_cache() {
    service.basic(BIRTH);
    store.put("tuvi:frame=disclaimer", "mới");
    version = 2;

    BasicReading r = service.basic(BIRTH);

    assertThat(r.knowledgeVersion()).isEqualTo(2);
    assertThat(section(r, "disclaimer").lines()).containsExactly("mới");
  }

  @Test
  void a_different_render_version_misses_the_cache() {
    service.basic(BIRTH);
    int finds = findCalls.size();

    new ReadingService(charts, knowledge, cachePort, ReadingService.RENDER_VERSION + 1)
        .basic(BIRTH);

    assertThat(findCalls.size()).isGreaterThan(finds);
    assertThat(cache).hasSize(2);
  }

  @Test
  void consecutive_missing_lines_collapse_into_one() {
    BasicReading r = service.basic(BIRTH);

    assertThat(section(r, "menh").lines()).containsExactly(MISSING);
    assertThat(r.sections()).hasSize(15);
  }

  @Test
  void a_failing_cache_is_best_effort_and_still_returns_the_reading() {
    failCache = true;

    BasicReading r = service.basic(BIRTH);

    assertThat(r.sections()).hasSize(15);
  }

  static final String TAI_DRAFT =
      "Tài lộc của con về sau có phần chững lại: tuổi trẻ thuận, tiền bạc khá dần lên, vì đại"
          + " hạn lúc tuổi trẻ đi qua cung Phúc Đức có Liêm Trinh Hóa Lộc; từ trung niên về sau ở"
          + " mức bình, thu chi đều đặn.";

  void taiFrames() {
    store.put("tuvi:palace=TaiBach", "INTRO");
    store.put("tuvi:frame=lifestage_tailoc_thuan", "Tiền bạc khá dần lên.");
    store.put("tuvi:frame=lifestage_tailoc_binh", "Thu chi đều đặn.");
  }

  @Test
  void a_topic_palace_keeps_its_intro_first_then_one_life_conclusion_from_the_template() {
    taiFrames();

    List<String> lines = section(service.basic(BIRTH), "TaiBach").lines();

    assertThat(lines.subList(0, 2)).containsExactly("INTRO", TAI_DRAFT);
    assertThat(lines).noneMatch(l -> l.contains("Tiền vận (khoảng") || l.contains("Lý do"));
  }

  @Test
  void the_models_wording_of_the_computed_facts_replaces_the_template_when_accepted() {
    taiFrames();
    List<List<PhrasingItem>> asked = new ArrayList<>();
    ReadingService phrased =
        new ReadingService(
            charts,
            knowledge,
            cachePort,
            items -> {
              asked.add(items);
              return new Phrased(Map.of("TaiBach", "Tài lộc của con thuận rồi bình."), true);
            });

    List<String> lines = section(phrased.basic(BIRTH), "TaiBach").lines();

    assertThat(lines.get(1)).isEqualTo("Tài lộc của con thuận rồi bình.");
    PhrasingItem item =
        asked.getFirst().stream().filter(i -> i.id().equals("TaiBach")).findFirst().orElseThrow();
    assertThat(item.draft()).isEqualTo(TAI_DRAFT);
    assertThat(item.facts())
        .containsExactly(
            "tuổi trẻ: 7/10, thuận",
            "trung niên: 6/10, bình",
            "về già: 6/10, bình",
            "cả đời: 6/10, xu hướng: về sau có phần chững lại",
            "sự kiện lá số: đại hạn lúc tuổi trẻ đi qua cung Phúc Đức có Liêm Trinh Hóa Lộc;"
                + " Liêm Trinh Hóa Lộc ở cung Phúc Đức, đối cung của Tài Bạch");
    assertThat(item.mustSay()).containsExactly("thuận", "bình");
    // names of the chart the facts do not hold may not be brought in
    assertThat(item.mustNotName())
        .contains("Thiên Tướng", "gặp hạn", "hạn khá nặng", "vượt qua")
        .doesNotContain("Tài Bạch", "Phúc Đức");
  }

  /** The fixture with Hóa Kỵ on every star of Tài Bạch and its tam phương: a heavy hạn. */
  Chart heavyTaiLoc() {
    Set<String> ky = Set.of("TaiBach", "Menh", "QuanLoc", "PhucDuc");
    List<Palace> palaces = new ArrayList<>();
    for (Palace p : chart.palaces()) {
      palaces.add(
          ky.contains(p.key())
              ? new Palace(
                  p.key(),
                  p.nameVi(),
                  p.branch(),
                  p.isBody(),
                  p.decade(),
                  ky(p.major()),
                  ky(p.minor()),
                  p.tuan(),
                  p.triet(),
                  p.adjective())
              : p);
    }
    return new Chart(
        chart.cucNameVi(),
        chart.thanPalace(),
        chart.tuan(),
        chart.triet(),
        palaces,
        chart.lunarBirthYear());
  }

  static List<StarPlacement> ky(List<StarPlacement> stars) {
    return stars.stream()
        .map(s -> new StarPlacement(s.key(), s.nameVi(), s.brightness(), "Ky"))
        .toList();
  }

  @Test
  void a_heavy_han_says_nang_and_closes_with_the_approved_way_past_it() {
    chart = heavyTaiLoc();
    store.put("tuvi:palace=TaiBach", "INTRO");
    store.put("tuvi:frame=lifestage_tailoc_nhieu_trac_tro", "Tiền bạc hay túng thiếu.");
    store.put(
        "tuvi:frame=lifestage_tailoc_vuot_han", "Nếu vượt qua được thì con biết giữ của hơn.");
    List<List<PhrasingItem>> asked = new ArrayList<>();
    ReadingService phrased =
        new ReadingService(
            charts,
            knowledge,
            cachePort,
            items -> {
              asked.add(items);
              return new Phrased(
                  Map.of(
                      "TaiBach", "Tài lộc của con cả đời có thể gặp hạn khá nặng, hay túng thiếu."),
                  true);
            });

    String line = section(phrased.basic(BIRTH), "TaiBach").lines().get(1);

    assertThat(line)
        .isEqualTo(
            "Tài lộc của con cả đời có thể gặp hạn khá nặng, hay túng thiếu. Nếu vượt qua được thì"
                + " con biết giữ của hơn.");
    PhrasingItem item =
        asked.getFirst().stream().filter(i -> i.id().equals("TaiBach")).findFirst().orElseThrow();
    assertThat(item.draft())
        .isEqualTo(
            "Tài lộc của con cả đời có phần trắc trở, có thể gặp hạn khá nặng: tiền bạc hay túng"
                + " thiếu, vì Thiên Phủ Hóa Kỵ ở cung Tài Bạch.");
    assertThat(item.mustSay()).containsExactly("hạn khá nặng");
    assertThat(item.mustNotName()).contains("vượt qua", "hạn nhẹ").doesNotContain("hạn khá nặng");
  }

  @Test
  void without_the_approved_way_past_a_heavy_han_the_conclusion_stands_alone() {
    chart = heavyTaiLoc();
    store.put("tuvi:frame=lifestage_tailoc_nhieu_trac_tro", "Tiền bạc hay túng thiếu.");

    List<String> lines = section(service.basic(BIRTH), "TaiBach").lines();

    assertThat(lines)
        .contains(
            "Tài lộc của con cả đời có phần trắc trở, có thể gặp hạn khá nặng: tiền bạc hay túng"
                + " thiếu, vì Thiên Phủ Hóa Kỵ ở cung Tài Bạch.");
  }

  @Test
  void without_a_reachable_model_the_template_shows_and_the_reading_is_not_cached() {
    taiFrames();
    ReadingService down =
        new ReadingService(charts, knowledge, cachePort, items -> new Phrased(Map.of(), false));

    BasicReading r = down.basic(BIRTH);

    assertThat(section(r, "TaiBach").lines()).contains(TAI_DRAFT);
    assertThat(cache).isEmpty();
  }

  @Test
  void no_sentence_is_said_twice_in_one_reading() {
    taiFrames();
    store.put("tuvi:star=ThienTuong", "Thiên Tướng cho con tính ngay thẳng. Con được người tin.");
    store.put("tuvi:palace=Menh", "Ở cung Mệnh ta đọc tính nết của con. Con được người tin.");

    BasicReading r = service.basic(BIRTH);

    List<String> sentences = new ArrayList<>();
    for (BasicReading.RenderedSection s : r.sections()) {
      for (String l : s.lines()) {
        if (!l.equals(MISSING)) {
          sentences.addAll(List.of(l.split("(?<=[.!?])\s+")));
        }
      }
    }
    assertThat(sentences).doesNotHaveDuplicates().contains("Con được người tin.");
  }

  @Test
  void without_served_stage_frames_the_palace_keeps_its_intro_and_no_conclusion() {
    store.put("tuvi:palace=TaiBach", "INTRO");

    List<String> lines = section(service.basic(BIRTH), "TaiBach").lines();

    assertThat(lines.getFirst()).isEqualTo("INTRO");
    assertThat(lines).noneMatch(l -> l.contains("của con về sau") || l.contains("cả đời"));
  }

  @Test
  void today_lists_four_areas_in_enum_order_with_daily_lines_and_rendered_frames() {
    for (Area a : Area.values()) {
      for (Level l : Level.values()) {
        store.put(KnowledgeKey.daily(a, l).value(), "line-" + a + "-" + l);
      }
    }
    store.put("tuvi:frame=today_opening", "Ngày {date}, âm {lunar}, {canchi}; cung {palace}.");
    store.put("tuvi:frame=today_closing", "Hết.");
    LocalDate date = LocalDate.of(2026, 11, 24);
    Map<Area, Level> expected = TodayScorer.score(chart, charts.daily(BIRTH, date).facts());

    TodayReading r = service.today(BIRTH, date);

    assertThat(r.areas()).extracting(TodayReading.AreaLine::area).containsExactly(Area.values());
    assertThat(r.areas())
        .extracting(TodayReading.AreaLine::label)
        .containsExactly("Công việc", "Đi lại", "Tiền bạc", "Sức khỏe");
    for (TodayReading.AreaLine a : r.areas()) {
      assertThat(a.level()).isEqualTo(expected.get(a.area()));
      assertThat(a.line()).isEqualTo("line-" + a.area() + "-" + expected.get(a.area()));
    }
    assertThat(r.opening()).isEqualTo("Ngày 24/11/2026, âm 13/10, Giáp Tý; cung .");
    assertThat(r.closing()).isEqualTo("Hết.");
    assertThat(r.lunar()).isEqualTo("13/10");
    assertThat(r.dayCanChi()).isEqualTo("Giáp Tý");
    assertThat(r.character()).isEqualTo("LaoThienCo");
  }

  @Test
  void today_with_missing_daily_records_uses_the_missing_frame() {
    TodayReading r = service.today(BIRTH, LocalDate.of(2026, 11, 24));

    assertThat(r.areas()).extracting(TodayReading.AreaLine::line).containsOnly(MISSING);
    assertThat(r.opening()).isEqualTo(MISSING);
  }

  @Test
  void a_missing_frame_that_is_itself_absent_renders_empty_never_an_error() {
    store.clear();

    BasicReading r = service.basic(BIRTH);

    assertThat(section(r, "menh").lines()).containsExactly("");
  }

  /** Tag phrases {@code P<key>}, advice {@code A<key>}, and the real approved templates. */
  private void serveTraitFrames() {
    for (TraitTag t : TraitTag.values()) {
      store.put("tuvi:frame=trait_" + t.key(), "P" + t.key());
      if (!t.strength()) {
        store.put("tuvi:frame=trait_advice_" + t.key(), "A" + t.key());
      }
    }
    try {
      for (String line :
          java.nio.file.Files.readAllLines(
              java.nio.file.Path.of("..", "..", "knowledge", "tuvi", "frames.vi.jsonl"))) {
        var node = JsonMapper.shared().readTree(line);
        String key = node.get("key").stringValue();
        if (key.matches("tuvi:frame=trait_(summary|lead|contrast|because).*")) {
          store.put(key, node.get("content").stringValue());
        }
      }
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static TraitSummary.Summary summary(
      List<TraitTag> strengths, TraitTag weakness, TraitTag lead, TraitTag contrast) {
    return new TraitSummary.Summary(
        strengths,
        Optional.ofNullable(weakness),
        Optional.ofNullable(lead),
        Optional.ofNullable(contrast),
        List.of(new TraitSummary.Reason(TraitSummary.Source.NAPAM, 2, "mệnh X")));
  }

  @Test
  void menh_opens_with_intro_then_summary_because_and_napam() {
    serveTraitFrames();
    store.put("tuvi:palace=Menh", "INTRO");
    store.put(KnowledgeKey.napam(NapAm.key(chart.lunarBirthYear())).value(), "NAPAM.");
    TraitSummary.Summary s = TraitSummary.of(chart).orElseThrow();
    List<String> expected = service.traitLines(s);

    List<String> lines = section(service.basic(BIRTH), "menh").lines();

    assertThat(expected).hasSize(2);
    assertThat(lines.subList(0, 4))
        .containsExactly("INTRO", expected.get(0), expected.get(1), "NAPAM.");
    // the nạp âm's leading trait is always said, and the nạp âm is among the reasons
    assertThat(lines.get(1)).contains("P" + s.lead().orElseThrow().key());
    assertThat(lines.get(2)).contains("mệnh " + NapAm.name(chart.lunarBirthYear()));
  }

  @Test
  void summary_left_out_when_a_trait_frame_is_not_served() {
    serveTraitFrames();
    store.put(KnowledgeKey.napam(NapAm.key(chart.lunarBirthYear())).value(), "NAPAM.");
    TraitTag lead = TraitSummary.of(chart).orElseThrow().lead().orElseThrow();
    store.remove("tuvi:frame=trait_" + lead.key());

    List<String> lines = section(service.basic(BIRTH), "menh").lines();

    assertThat(lines).noneMatch(l -> l.startsWith("Nhìn chung") || l.startsWith("Ta nói vậy"));
    assertThat(lines).contains("NAPAM.");
  }

  @Test
  void template_choice_keeps_the_napam_lead_in_every_case() {
    serveTraitFrames();
    // strength lead: it is the first strength
    assertThat(service.traitLines(summary(List.of(BEN_BI, NE_NEP), CA_NE, BEN_BI, null)))
        .containsExactly(
            "Nhìn chung, con là người Pben_bi, lại Pne_nep, nhưng dễ Pca_ne; con nên Aca_ne.",
            "Ta nói vậy vì mệnh X.");
    assertThat(service.traitLines(summary(List.of(BEN_BI), null, BEN_BI, null)))
        .first()
        .isEqualTo("Nhìn chung, con là người Pben_bi; ta mong con giữ được những nét đó.");
    // weakness lead (the owner's Sơn Đầu Hỏa example): said first, its advice closes
    assertThat(service.traitLines(summary(List.of(NE_NEP, NHAN_HAU), CA_NE, NONG_TINH, null)))
        .first()
        .isEqualTo(
            "Nhìn chung, con dễ Pnong_tinh nhưng là người Pne_nep, lại Pnhan_hau; con cũng dễ"
                + " Pca_ne. Con nên Anong_tinh.");
    assertThat(service.traitLines(summary(List.of(), null, NONG_TINH, null)))
        .first()
        .isEqualTo("Nhìn chung, con dễ Pnong_tinh; con nên Anong_tinh.");
    // an opposite star trait: bề ngoài (stars) … trong lòng (nạp âm) …
    assertThat(service.traitLines(summary(List.of(CHU_DAO), null, NONG_TINH, DIEM_TINH)))
        .first()
        .isEqualTo(
            "Nhìn chung, bề ngoài con Pdiem_tinh nhưng trong lòng dễ Pnong_tinh; con cũng là người"
                + " Pchu_dao. Con nên Anong_tinh.");
    assertThat(service.traitLines(summary(List.of(), null, DIEM_TINH, NONG_TINH)))
        .first()
        .isEqualTo(
            "Nhìn chung, bề ngoài con dễ Pnong_tinh nhưng trong lòng là người Pdiem_tinh. Con nên"
                + " Anong_tinh.");
    // no lead and a single strength: nothing fits
    assertThat(service.traitLines(summary(List.of(BEN_BI), null, null, null))).isEmpty();
  }

  @Test
  void the_summary_wins_over_a_later_identical_sentence() {
    serveTraitFrames();
    store.put("tuvi:frame=trait_because", "Ta nói vậy vì {reasons}. Câu này lặp lại nhiều lần.");
    store.put("tuvi:palace=PhuMau", "Câu này lặp lại nhiều lần. Còn câu này thì mới.");

    BasicReading r = service.basic(BIRTH);

    assertThat(section(r, "menh").lines()).anyMatch(l -> l.endsWith("Câu này lặp lại nhiều lần."));
    assertThat(section(r, "PhuMau").lines().getFirst()).isEqualTo("Còn câu này thì mới.");
  }

  @Test
  void the_personality_summary_is_phrased_by_the_model_in_the_same_call_with_template_fallback() {
    serveTraitFrames();
    TraitSummary.Summary s = TraitSummary.of(chart).orElseThrow();
    TraitTag lead = s.lead().orElseThrow();
    List<List<PhrasingItem>> asked = new ArrayList<>();
    ReadingService phrased =
        new ReadingService(
            charts,
            knowledge,
            cachePort,
            items -> {
              asked.add(items);
              return new Phrased(Map.of("traits_menh", "Con là người tốt mà dễ cả nể."), true);
            });

    List<String> lines = section(phrased.basic(BIRTH), "menh").lines();

    assertThat(asked).hasSize(1);
    PhrasingItem item =
        asked.getFirst().stream()
            .filter(i -> i.id().equals("traits_menh"))
            .findFirst()
            .orElseThrow();
    // the model must keep the nạp âm's leading trait and may only use these facts
    assertThat(item.facts().getFirst())
        .isEqualTo("nét chính của mệnh nạp âm, phải giữ: P" + lead.key());
    assertThat(item.facts())
        .containsAll(s.reasons().stream().map(r -> "vì: " + r.factVi()).toList());
    assertThat(item.mustSay()).contains("P" + lead.key());
    s.strengths().forEach(t -> assertThat(item.mustSay()).contains("P" + t.key()));
    assertThat(item.draft()).isEqualTo(service.traitLines(s).getFirst());
    assertThat(item.mustNotName()).doesNotContain("Mệnh");
    assertThat(lines).contains("Con là người tốt mà dễ cả nể.");
    assertThat(lines.get(lines.indexOf("Con là người tốt mà dễ cả nể.") + 1))
        .startsWith("Ta nói vậy vì ");

    // no model reachable: the template draft shows
    cache.clear();
    List<String> fallback =
        section(
                new ReadingService(
                        charts, knowledge, cachePort, items -> new Phrased(Map.of(), false))
                    .basic(BIRTH),
                "menh")
            .lines();
    assertThat(fallback).contains(item.draft());
  }

  @Test
  void render_version_is_9() {
    assertThat(ReadingService.RENDER_VERSION).isEqualTo(9);
  }

  private static BasicReading.RenderedSection section(BasicReading r, String id) {
    return r.sections().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
  }
}
