package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.FlowLayer.Mutagen;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.ReadingPlan;
import dev.platform.reading.tuvi.domain.StarPlacement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class QaContextBuilderTest {

  private final Chart chart = ChartFixture.load();

  private List<List<KnowledgeKey>> chains(String... palaces) {
    List<List<KnowledgeKey>> out = new ArrayList<>();
    for (String key : palaces) {
      ReadingPlan.palaceLines(chart, chart.palace(key))
          .forEach(line -> out.add(line.lookupOrder()));
    }
    return out;
  }

  @Test
  void tinh_duyen_chains_are_menh_then_phu_the_lines() {
    QaContext ctx =
        QaContextBuilder.build(chart, Optional.empty(), QaTopic.TinhDuyen, "tình duyên ra sao");
    assertThat(ctx.lookupChains()).isEqualTo(chains("Menh", "PhuThe"));
    assertThat(ctx.facts())
        .extracting(PalaceFact::palaceNameVi)
        .containsExactly(chart.palace("Menh").nameVi(), chart.palace("PhuThe").nameVi());
    assertThat(ctx.years()).isEmpty();
  }

  @Test
  void facts_render_stars_with_vietnamese_brightness_and_tu_hoa() {
    QaContext ctx = QaContextBuilder.build(chart, Optional.empty(), QaTopic.GiaDao, "x");
    List<String> all = ctx.facts().stream().flatMap(f -> f.stars().stream()).toList();
    assertThat(all).isNotEmpty();
    assertThat(all)
        .allMatch(s -> s.matches(".+ \\((Miếu|Vượng|Đắc|Bình|Hãm)(, Hóa (Lộc|Quyền|Khoa|Kỵ))?\\)"));
  }

  @Test
  void star_rendering_handles_missing_brightness_and_mutagen() {
    assertThat(QaContextBuilder.renderStar(new StarPlacement("k", "Sao", null, "Ky")))
        .isEqualTo("Sao (Hóa Kỵ)");
    assertThat(QaContextBuilder.renderStar(new StarPlacement("k", "Sao", null, null)))
        .isEqualTo("Sao");
    assertThat(QaContextBuilder.renderStar(new StarPlacement("k", "Sao", "Mieu", "Quyen")))
        .isEqualTo("Sao (Miếu, Hóa Quyền)");
  }

  private static Map<Integer, FlowLayer> layers(Object... yearThenLayer) {
    Map<Integer, FlowLayer> out = new LinkedHashMap<>();
    for (int i = 0; i < yearThenLayer.length; i += 2) {
      out.put((Integer) yearThenLayer[i], (FlowLayer) yearThenLayer[i + 1]);
    }
    return out;
  }

  private static TimingIntent asked(Integer... years) {
    return new TimingIntent(false, List.of(years));
  }

  @Test
  void van_nam_carries_this_years_flow() {
    StarPlacement star = chart.palace("Menh").major().get(0);
    FlowLayer yearly = ChartFixture.layer("QuanLoc", new Mutagen(star.key(), "Loc"));
    QaContext ctx =
        QaContextBuilder.build(chart, Optional.of(yearly), QaTopic.VanNam, "năm nay thế nào");
    assertThat(ctx.facts())
        .extracting(PalaceFact::palaceNameVi)
        .containsExactly(chart.palace("Menh").nameVi(), chart.palace("QuanLoc").nameVi());
    assertThat(ctx.years()).hasSize(1);
    assertThat(ctx.years().get(0).label()).isEqualTo("Năm nay");
    assertThat(ctx.years().get(0).flow())
        .isEqualTo("lưu niên ở cung Quan Lộc; Tứ Hóa năm: " + star.nameVi() + " Hóa Lộc");
    assertThat(ctx.askedYears()).isEmpty();
  }

  @Test
  void yearly_flow_without_mutagens_has_no_tu_hoa_part() {
    QaContext ctx =
        QaContextBuilder.build(
            chart, Optional.of(ChartFixture.layer("QuanLoc")), QaTopic.VanNam, "x");
    assertThat(ctx.years().get(0).flow()).isEqualTo("lưu niên ở cung Quan Lộc");
  }

  @Test
  void other_topics_ignore_the_yearly_layer_when_no_year_is_asked() {
    QaContext ctx =
        QaContextBuilder.build(
            chart, Optional.of(ChartFixture.layer("QuanLoc")), QaTopic.TaiLoc, "x");
    assertThat(ctx.years()).isEmpty();
  }

  // ---- golden cases: one year, two years, a range, no year (chart born lunar 1994) ----

  @Test
  void one_named_year_is_labelled_and_tied_to_the_topic_palace() {
    FlowLayer y2027 = ChartFixture.layer("QuanLoc", new Mutagen("ThamLang", "Ky"));
    QaContext ctx =
        QaContextBuilder.build(
            chart, layers(2027, y2027), QaTopic.TinhDuyen, "x", asked(2027), 2026);

    assertThat(ctx.askedYears()).containsExactly(2027);
    YearFact y = ctx.years().getFirst();
    assertThat(y.label()).isEqualTo("Năm 2027 (năm sau)");
    // age 34 in 2027: the Phúc Đức decade (26–35), calendar 2019–2028
    assertThat(y.decade()).isEqualTo("đại hạn ở cung Phúc Đức (2019–2028)");
    assertThat(y.hits())
        .containsExactly(
            new YearFact.Hit(
                "Phu Thê", "Kỵ", "Tham Lang", KnowledgeKey.palaceTuhoa("PhuThe", "Ky")));
    assertThat(y.line("tình duyên"))
        .isEqualTo(
            "Năm 2027 (năm sau): lưu niên ở cung Quan Lộc; Tứ Hóa năm: Tham Lang Hóa Kỵ;"
                + " đại hạn ở cung Phúc Đức (2019–2028); với chuyện tình duyên:"
                + " Tham Lang Hóa Kỵ vào cung Phu Thê");
    assertThat(ctx.timing()).isEmpty();
  }

  @Test
  void this_year_and_next_year_each_get_their_own_flow() {
    FlowLayer now = ChartFixture.layer("PhuThe", new Mutagen("TuVi", "Quyen"));
    FlowLayer next = ChartFixture.layer("TaiBach", new Mutagen("ThienLuong", "Loc"));
    QaContext ctx =
        QaContextBuilder.build(
            chart,
            layers(2026, now, 2027, next),
            QaTopic.TinhDuyen,
            "năm nay và năm sau tình duyên",
            asked(2026, 2027),
            2026);

    assertThat(ctx.years())
        .extracting(YearFact::label)
        .containsExactly("Năm 2026 (năm nay)", "Năm 2027 (năm sau)");
    // 2026: lưu niên on Phu Thê itself, and Tử Vi (in Phu Thê) Hóa Quyền
    assertThat(ctx.years().get(0).hitsText())
        .isEqualTo("lưu niên vào đúng cung Phu Thê, Tử Vi Hóa Quyền vào cung Phu Thê");
    // 2027: Thiên Lương sits in Phụ Mẫu, not a love palace
    assertThat(ctx.years().get(1).hits()).isEmpty();
    assertThat(ctx.years().get(1).line("tình duyên"))
        .endsWith("với chuyện tình duyên: Tứ Hóa năm không vào cung nào của chủ đề");
  }

  @Test
  void a_range_of_years_keeps_calendar_order_and_crosses_decades() {
    QaContext ctx =
        QaContextBuilder.build(
            chart,
            layers(
                2028, ChartFixture.layer("Menh"),
                2029, ChartFixture.layer("PhuMau"),
                2030, ChartFixture.layer("PhucDuc")),
            QaTopic.SuNghiep,
            "x",
            asked(2028, 2029, 2030),
            2026);

    assertThat(ctx.years())
        .extracting(YearFact::label)
        .containsExactly("Năm 2028", "Năm 2029", "Năm 2030");
    assertThat(ctx.years())
        .extracting(YearFact::decade)
        .containsExactly(
            "đại hạn ở cung Phúc Đức (2019–2028)",
            "đại hạn ở cung Điền Trạch (2029–2038)",
            "đại hạn ở cung Điền Trạch (2029–2038)");
  }

  @Test
  void no_named_year_means_no_year_facts_for_an_ordinary_topic() {
    QaContext ctx =
        QaContextBuilder.build(
            chart,
            layers(2026, ChartFixture.layer("PhuThe")),
            QaTopic.TinhDuyen,
            "tình duyên ra sao",
            TimingIntent.NONE,
            2026);
    assertThat(ctx.years()).isEmpty();
    assertThat(ctx.askedYears()).isEmpty();
  }

  @Test
  void van_nam_with_a_named_year_grounds_on_that_years_palace() {
    QaContext ctx =
        QaContextBuilder.build(
            chart,
            layers(2028, ChartFixture.layer("TaiBach")),
            QaTopic.VanNam,
            "x",
            asked(2028),
            2026);
    assertThat(ctx.facts())
        .extracting(PalaceFact::palaceNameVi)
        .containsExactly("Mệnh", "Tài Bạch");
  }

  /**
   * Prod 2026-12-11: "vận năm 2027" with lưu niên in Phụ Mẫu was read as a family reading (the
   * palace's passages describe the parents). The year's palace keeps its facts but no passages, and
   * the year gets each life area's computed level.
   */
  @Test
  void van_nam_reads_every_area_of_the_year_and_no_people_of_the_flow_palace() {
    FlowLayer layer = ChartFixture.layer("PhuMau");
    QaContext ctx =
        QaContextBuilder.build(chart, layers(2027, layer), QaTopic.VanNam, "x", asked(2027), 2026);

    assertThat(ctx.facts()).extracting(PalaceFact::palaceNameVi).containsExactly("Mệnh", "Phụ Mẫu");
    assertThat(ctx.palaceChains().get(1)).isEmpty();
    assertThat(ctx.lookupChains()).isEqualTo(ctx.palaceChains().get(0));
    String areas = ctx.timing().get(ctx.timing().size() - 1);
    assertThat(areas).startsWith("Năm 2027 từng mặt (kết luận tính sẵn): sự nghiệp ");
    for (QaTopic area : QaContextBuilder.AREAS) {
      assertThat(areas)
          .contains(
              area.labelVi() + " " + YearlyVerdict.of(chart, area, 2027, layer).level().wordVi());
    }
    // other topics get no area line
    assertThat(
            QaContextBuilder.build(
                    chart, layers(2027, layer), QaTopic.TaiLoc, "x", asked(2027), 2026)
                .timing())
        .noneMatch(l -> l.contains("từng mặt"));
  }

  @Test
  void timing_intent_adds_the_thoi_van_lines_of_the_topic_palaces() {
    QaContext ctx =
        QaContextBuilder.build(
            chart, Map.of(), QaTopic.TinhDuyen, "khi nào", new TimingIntent(true, List.of()), 2026);
    assertThat(ctx.timing())
        .isEqualTo(TimingLines.lines(chart, List.of("Menh", "PhuThe"), 2026))
        // current đại hạn and Phu Thê's flow year; its đại hạn (age 106) is past any plausible age
        .hasSize(2);
    assertThat(ctx.years()).isEmpty();
    assertThat(QaContextBuilder.build(chart, Optional.empty(), QaTopic.TinhDuyen, "x").timing())
        .isEmpty();
  }

  @Test
  void tuan_and_triet_flags_follow_the_chart() {
    QaContext ctx = QaContextBuilder.build(chart, Optional.empty(), QaTopic.GiaDao, "x");
    for (PalaceFact f : ctx.facts()) {
      Palace p =
          chart.palaces().stream()
              .filter(x -> x.nameVi().equals(f.palaceNameVi()))
              .findFirst()
              .orElseThrow();
      assertThat(f.tuan()).isEqualTo(chart.inTuan(p));
      assertThat(f.triet()).isEqualTo(chart.inTriet(p));
    }
  }
}
