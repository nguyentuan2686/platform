package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.FlowLayer.FlowStar;
import dev.platform.reading.tuvi.domain.FlowLayer.Mutagen;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Reason;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Verdict;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The approved point table. Main fixture (lunar 1994): Phu Thê at Dậu with Tử Vi, Tham Lang, in
 * Tuần and Triệt; its tam phương is Quan Lộc (Mão, opposite: Đào Hoa), Phúc Đức (Sửu: Liêm Trinh
 * natal Hóa Lộc, the 2019–2028 đại hạn) and Thiên Di (Tỵ: Hồng Loan); Mệnh (Hợi) has Thiên Hỷ and
 * Cô Thần, Tài Bạch (Mùi) Quả Tú.
 */
class YearlyVerdictTest {

  final Chart chart = ChartFixture.load();

  static FlowLayer layer(String palace, List<FlowStar> stars, Mutagen... mutagens) {
    return new FlowLayer(palace, "Wu", "Bing", List.of(mutagens), stars);
  }

  static int points(Verdict v) {
    return v.reasons().stream().mapToInt(Reason::points).sum();
  }

  @Test
  void tam_phuong_is_the_palace_its_opposite_and_its_two_trines() {
    assertThat(YearlyVerdict.tamPhuong(chart, chart.palace("PhuThe")))
        .containsExactly("PhuThe", "QuanLoc", "PhucDuc", "ThienDi");
  }

  @Test
  void hoa_loc_on_the_love_palace_with_its_stars_tuan_triet_and_the_decade_add_up() {
    // lưu niên Tật Ách; Tham Lang (in Phu Thê) Hóa Lộc
    Verdict v =
        YearlyVerdict.of(
            chart,
            QaTopic.TinhDuyen,
            2026,
            layer("TatAch", List.of(), new Mutagen("ThamLang", "Loc")));

    // +2 Lộc, −1 Tuần, −1 Triệt, +1 đại hạn Phúc Đức with Liêm Trinh Hóa Lộc,
    // +1 Hồng Loan (Thiên Di), +1 Đào Hoa (Quan Lộc) = 3
    assertThat(v.score()).isEqualTo(3);
    assertThat(v.level()).isEqualTo(Level.THUAN);
    assertThat(v.reasons()).hasSize(YearlyVerdict.MAX_REASONS);
    assertThat(v.reasons().getFirst())
        .isEqualTo(new Reason("loc_on_topic", 2, "Hóa Lộc năm (Tham Lang) vào cung Phu Thê", ""));
  }

  @Test
  void hoa_ky_on_the_love_palace_turns_the_year_difficult() {
    Verdict v =
        YearlyVerdict.of(
            chart, QaTopic.TinhDuyen, 2026, layer("TatAch", List.of(), new Mutagen("TuVi", "Ky")));

    // −2 Kỵ, −2 Tuần/Triệt, +1 đại hạn, +2 love stars = −1
    assertThat(v.score()).isEqualTo(-1);
    assertThat(v.level()).isEqualTo(Level.BINH);
    assertThat(v.reasons().getFirst().code()).isEqualTo("ky_on_topic");
  }

  @Test
  void hoa_on_the_tam_phuong_counts_one_point_and_names_the_relation() {
    // Phá Quân sits in Thiên Di, a trine of Phu Thê
    Verdict ky =
        YearlyVerdict.of(
            chart,
            QaTopic.TinhDuyen,
            2026,
            layer("TatAch", List.of(), new Mutagen("PhaQuan", "Ky")));
    assertThat(ky.reasons())
        .contains(
            new Reason(
                "ky_on_tam_phuong",
                -1,
                "Hóa Kỵ năm (Phá Quân) ở cung Thiên Di, tam hợp với Phu Thê",
                ""));
  }

  @Test
  void the_same_hoa_on_tam_phuong_and_on_the_luu_nien_palace_is_one_reason_with_both_points() {
    Verdict v =
        YearlyVerdict.of(
            chart,
            QaTopic.TinhDuyen,
            2026,
            layer("ThienDi", List.of(), new Mutagen("VuKhuc", "Loc")));
    assertThat(v.reasons())
        .contains(
            new Reason(
                "loc_on_tam_phuong",
                2,
                "Hóa Lộc năm (Vũ Khúc) ở cung Thiên Di, tam hợp với Phu Thê, cũng là lưu niên của"
                    + " năm",
                ""));
  }

  @Test
  void the_year_lighting_the_topic_palace_adds_one() {
    Verdict v = YearlyVerdict.of(chart, QaTopic.SuNghiep, 2026, layer("QuanLoc", List.of()));
    assertThat(v.reasons())
        .contains(
            new Reason("year_on_topic", 1, "lưu niên năm 2026 đi vào đúng cung Quan Lộc", ""));
  }

  @Test
  void lonely_stars_on_the_luu_nien_palace_count_against_love() {
    // lưu niên Mệnh carries Cô Thần (and Thiên Hỷ, which counts for love too)
    // the love stars already reach their cap elsewhere, so only Cô Thần changes the score
    int onMenh = YearlyVerdict.of(chart, QaTopic.TinhDuyen, 2026, layer("Menh", List.of())).score();
    int elsewhere =
        YearlyVerdict.of(chart, QaTopic.TinhDuyen, 2026, layer("TatAch", List.of())).score();
    assertThat(onMenh).isEqualTo(elsewhere - 1);
    // a chart where it is the strongest fact names it
    Verdict alone = YearlyVerdict.of(chart, QaTopic.TinhDuyen, 2026, layer("TaiBach", List.of()));
    assertThat(alone.score()).isEqualTo(elsewhere - 1); // Quả Tú on lưu niên Tài Bạch
  }

  @Test
  void luu_love_stars_count_with_the_natal_ones_up_to_two() {
    FlowLayer withLuu =
        layer(
            "TatAch",
            List.of(new FlowStar("HongLoan", "PhucDuc"), new FlowStar("DaoHoa", "PhuThe")));
    Verdict v = YearlyVerdict.of(chart, QaTopic.TinhDuyen, 2026, withLuu);
    // natal Hồng Loan and Đào Hoa already reach the cap: the lưu ones add nothing more
    assertThat(v.score())
        .isEqualTo(
            YearlyVerdict.of(chart, QaTopic.TinhDuyen, 2026, layer("TatAch", List.of())).score());

    // on another topic the love stars never count
    assertThat(YearlyVerdict.of(chart, QaTopic.TaiLoc, 2026, withLuu).reasons())
        .noneMatch(r -> r.code().equals("love_star"));
  }

  @Test
  void luu_love_stars_alone_lift_a_chart_without_natal_ones() {
    Chart c3 = ChartFixture.load("/verdict/chart-1.json");
    FlowLayer plain = ChartFixture.yearly("/verdict/yearly-1-2027.json");
    FlowLayer luu =
        new FlowLayer(
            plain.palaceKey(),
            plain.branch(),
            plain.stem(),
            plain.mutagens(),
            List.of(new FlowStar("HongLoan", "PhuThe"), new FlowStar("ThienHy", "QuanLoc")));
    Verdict before = YearlyVerdict.of(c3, QaTopic.TinhDuyen, 2027, plain);
    Verdict after = YearlyVerdict.of(c3, QaTopic.TinhDuyen, 2027, luu);
    assertThat(after.score()).isEqualTo(before.score() + 2);
    assertThat(after.reasons().stream().map(Reason::factVi))
        .anyMatch(f -> f.startsWith("lưu Hồng Loan ở cung Phu Thê"));
  }

  @Test
  void a_year_where_nothing_applies_is_binh_with_an_honest_reason() {
    Chart c1 = ChartFixture.load("/verdict/chart-1.json");
    Verdict v =
        YearlyVerdict.of(
            c1, QaTopic.SucKhoe, 2027, ChartFixture.yearly("/verdict/yearly-1-2027.json"));
    assertThat(v.level()).isEqualTo(Level.BINH);
    assertThat(v.score()).isZero();
    assertThat(v.reasons())
        .containsExactly(
            new Reason(
                "none",
                0,
                "năm 2027 không có sao nào của năm tác động vào cung Tật Ách và tam phương của cung"
                    + " ấy",
                ""));
  }

  @Test
  void reasons_are_strongest_first_and_at_most_three() {
    Verdict v =
        YearlyVerdict.of(
            chart,
            QaTopic.TinhDuyen,
            2026,
            layer("TatAch", List.of(), new Mutagen("ThamLang", "Loc")));
    List<Integer> strength = v.reasons().stream().map(r -> Math.abs(r.points())).toList();
    assertThat(strength).isSortedAccordingTo((a, b) -> b - a);
  }

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource({
    "6,RAT_THUAN",
    "4,RAT_THUAN",
    "3,THUAN",
    "2,THUAN",
    "1,BINH",
    "0,BINH",
    "-1,BINH",
    "-2,TRAC_TRO",
    "-3,TRAC_TRO",
    "-4,NHIEU_TRAC_TRO",
    "-7,NHIEU_TRAC_TRO"
  })
  void levels_follow_the_approved_thresholds(int score, Level level) {
    assertThat(Level.of(score)).isEqualTo(level);
  }

  /**
   * Golden: three generic charts (chart-svc, birth data unrelated to any user) and their real 2026–
   * 2028 yearly layers. Verdicts must differ between years and between charts.
   */
  @ParameterizedTest(name = "chart {0} {1}")
  @CsvSource({
    "1, TinhDuyen, THUAN,    BINH,     BINH",
    "1, SuNghiep,  THUAN,    THUAN,    BINH",
    "1, TaiLoc,    THUAN,    BINH,     TRAC_TRO",
    "1, SucKhoe,   BINH,     BINH,     BINH",
    "2, TinhDuyen, BINH,     BINH,     THUAN",
    "2, SucKhoe,   BINH,     TRAC_TRO, TRAC_TRO",
    "2, GiaDao,    BINH,     BINH,     TRAC_TRO",
    "3, TinhDuyen, BINH,     BINH,     THUAN",
    "3, SuNghiep,  BINH,     BINH,     THUAN",
    "3, GiaDao,    BINH,     TRAC_TRO, BINH"
  })
  void golden_verdicts(int c, QaTopic topic, Level y2026, Level y2027, Level y2028) {
    Chart chart = ChartFixture.load("/verdict/chart-" + c + ".json");
    List<Level> got =
        List.of(2026, 2027, 2028).stream()
            .map(
                y ->
                    YearlyVerdict.of(
                            chart,
                            topic,
                            y,
                            ChartFixture.yearly("/verdict/yearly-" + c + "-" + y + ".json"))
                        .level())
            .toList();
    assertThat(got).containsExactly(y2026, y2027, y2028);
  }

  @Test
  void the_golden_charts_do_not_all_agree() {
    Set<List<Level>> love = new HashSet<>();
    for (int c = 1; c <= 3; c++) {
      Chart chart = ChartFixture.load("/verdict/chart-" + c + ".json");
      List<Level> years = new java.util.ArrayList<>();
      for (int y = 2026; y <= 2028; y++) {
        years.add(
            YearlyVerdict.of(
                    chart,
                    QaTopic.TinhDuyen,
                    y,
                    ChartFixture.yearly("/verdict/yearly-" + c + "-" + y + ".json"))
                .level());
      }
      assertThat(new HashSet<>(years))
          .as("chart %d differs between years", c)
          .hasSizeGreaterThan(1);
      love.add(years);
    }
    assertThat(love).as("charts differ").hasSizeGreaterThan(1);
  }

  @ParameterizedTest
  @CsvSource({
    "love_star, daohoa",
    "ky_on_topic, ky",
    "ky_on_tam_phuong, ky",
    "ky_on_luu_menh, ky",
    "decade_ky, ky",
    "loc_on_topic, loc",
    "decade_loc, loc",
    "quyen_on_topic, ''",
    "none, ''"
  })
  void the_situation_is_named_by_the_strongest_reason(String code, String situation) {
    Verdict v =
        new Verdict(2026, QaTopic.TinhDuyen, Level.BINH, 0, List.of(new Reason(code, 1, "x", "")));

    assertThat(v.situation()).isEqualTo(situation);
  }
}
