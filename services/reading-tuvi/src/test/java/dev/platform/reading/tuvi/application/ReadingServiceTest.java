package dev.platform.reading.tuvi.application;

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
      "Tài lộc của con về sau có phần chững lại: thuở nhỏ (khoảng 6–35 tuổi) thuận, tiền bạc khá"
          + " dần lên, vì đại hạn 26–35 tuổi đi qua cung Phúc Đức có Liêm Trinh Hóa Lộc; từ trung"
          + " niên về sau (khoảng 36–85 tuổi) ở mức bình, thu chi đều đặn.";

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
            "tiền vận (khoảng 6–35 tuổi): 7/10, thuận",
            "trung vận (khoảng 36–55 tuổi): 6/10, bình",
            "hậu vận (khoảng 56–85 tuổi): 6/10, bình",
            "cả đời: 6/10, xu hướng: về sau có phần chững lại",
            "sự kiện lá số: đại hạn 26–35 tuổi đi qua cung Phúc Đức có Liêm Trinh Hóa Lộc;"
                + " Liêm Trinh Hóa Lộc ở cung Phúc Đức, đối cung của Tài Bạch");
    assertThat(item.mustSay()).containsExactly("thuận", "bình");
    // names of the chart the facts do not hold may not be brought in
    assertThat(item.mustNotName()).contains("Thiên Tướng").doesNotContain("Tài Bạch", "Phúc Đức");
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

  /** Every trait frame served: phrase {@code P<key>}, advice {@code A<key>}, the real templates. */
  private void serveTraitFrames() {
    for (TraitTag t : TraitTag.values()) {
      store.put("tuvi:frame=trait_" + t.key(), "P" + t.key());
      if (!t.strength()) {
        store.put("tuvi:frame=trait_advice_" + t.key(), "A" + t.key());
      }
    }
    store.put(
        "tuvi:frame=trait_summary",
        "Tóm lại, con là người {s1}, lại {s2}, nhưng dễ {w}; con nên {advice}.");
    store.put(
        "tuvi:frame=trait_summary_one",
        "Tóm lại, con là người {s1}, nhưng dễ {w}; con nên {advice}.");
    store.put(
        "tuvi:frame=trait_summary_nowk",
        "Tóm lại, con là người {s1}, lại {s2}; ta mong con giữ được những nét đó.");
    store.put("tuvi:frame=trait_because", "Ta nói vậy vì {reasons}.");
  }

  @Test
  void menh_opens_with_intro_then_summary_because_and_napam() {
    serveTraitFrames();
    store.put("tuvi:palace=Menh", "INTRO");
    store.put(KnowledgeKey.napam(NapAm.key(chart.lunarBirthYear())).value(), "NAPAM.");
    TraitSummary.Summary s = TraitSummary.of(chart).orElseThrow();

    List<String> lines = section(service.basic(BIRTH), "menh").lines();

    String w = s.weakness().orElseThrow().key();
    assertThat(lines.get(0)).isEqualTo("INTRO");
    assertThat(lines.get(1))
        .isEqualTo(
            "Tóm lại, con là người P"
                + s.strengths().get(0).key()
                + ", lại P"
                + s.strengths().get(1).key()
                + ", nhưng dễ P"
                + w
                + "; con nên A"
                + w
                + ".");
    assertThat(lines.get(2))
        .isEqualTo(
            "Ta nói vậy vì "
                + TraitSummary.joinVi(
                    s.reasons().stream().map(TraitSummary.Reason::factVi).toList())
                + ".");
    assertThat(lines.get(3)).isEqualTo("NAPAM.");
  }

  @Test
  void summary_left_out_when_a_trait_frame_is_not_served() {
    serveTraitFrames();
    store.put(KnowledgeKey.napam(NapAm.key(chart.lunarBirthYear())).value(), "NAPAM.");
    TraitTag w = TraitSummary.of(chart).orElseThrow().weakness().orElseThrow();
    store.remove("tuvi:frame=trait_" + w.key());

    List<String> lines = section(service.basic(BIRTH), "menh").lines();

    assertThat(lines).noneMatch(l -> l.startsWith("Tóm lại") || l.startsWith("Ta nói vậy"));
    assertThat(lines).contains("NAPAM.");
  }

  @Test
  void template_choice_by_strengths_and_weakness() {
    serveTraitFrames();
    List<TraitSummary.Reason> why =
        List.of(new TraitSummary.Reason(TraitSummary.Source.NAPAM, 2, "mệnh X"));
    assertThat(
            service.traitLines(
                new TraitSummary.Summary(
                    List.of(TraitTag.BEN_BI), Optional.of(TraitTag.CA_NE), why)))
        .containsExactly(
            "Tóm lại, con là người Pben_bi, nhưng dễ Pca_ne; con nên Aca_ne.",
            "Ta nói vậy vì mệnh X.");
    assertThat(
            service.traitLines(
                new TraitSummary.Summary(
                    List.of(TraitTag.BEN_BI, TraitTag.NE_NEP), Optional.empty(), why)))
        .first()
        .isEqualTo(
            "Tóm lại, con là người Pben_bi, lại Pne_nep; ta mong con giữ được những nét đó.");
    assertThat(
            service.traitLines(
                new TraitSummary.Summary(List.of(TraitTag.BEN_BI), Optional.empty(), why)))
        .isEmpty();
    assertThat(
            service.traitLines(
                new TraitSummary.Summary(List.of(), Optional.of(TraitTag.CA_NE), why)))
        .isEmpty();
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
    String w = s.weakness().orElseThrow().key();
    assertThat(item.facts())
        .startsWith(
            "điểm mạnh: P" + s.strengths().get(0).key(),
            "điểm mạnh: P" + s.strengths().get(1).key(),
            "điểm yếu: P" + w + "; lời khuyên: A" + w);
    assertThat(item.facts().subList(3, item.facts().size()))
        .containsExactlyElementsOf(
            s.reasons().stream().map(r -> "vì: " + r.factVi()).toList());
    assertThat(item.mustSay())
        .containsExactly(
            "P" + s.strengths().get(0).key(), "P" + s.strengths().get(1).key(), "P" + w);
    assertThat(item.draft()).startsWith("Tóm lại, con là người P");
    assertThat(item.mustNotName()).doesNotContain("Mệnh");
    assertThat(lines).contains("Con là người tốt mà dễ cả nể.");
    assertThat(lines.get(lines.indexOf("Con là người tốt mà dễ cả nể.") + 1)).startsWith("Ta nói vậy vì ");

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
  void render_version_is_8() {
    assertThat(ReadingService.RENDER_VERSION).isEqualTo(8);
  }

  private static BasicReading.RenderedSection section(BasicReading r, String id) {
    return r.sections().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
  }
}
