package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import java.util.List;
import org.junit.jupiter.api.Test;

class TimingLinesTest {

  private final Chart chart = ChartFixture.load(); // lunar birth year 1994

  @Test
  void current_decade_then_each_topic_palace_except_menh() {
    assertThat(TimingLines.lines(chart, List.of("Menh", "QuanLoc", "PhucDuc"), 2026))
        .containsExactly(
            "Đại hạn hiện tại (năm 2026): cung Phúc Đức có Liêm Trinh (Đắc, Hóa Lộc), Thất Sát (Đắc);"
                + " năm 2019–2028",
            "Đại hạn cung Quan Lộc: năm 2039–2048",
            "Lưu niên vào cung Quan Lộc: năm 2035 (Ất Mão)",
            "Đại hạn cung Phúc Đức: năm 2019–2028 (đang đi)",
            "Lưu niên vào cung Phúc Đức: năm 2033 (Quý Sửu)");
  }

  @Test
  void past_decades_are_marked_and_no_current_decade_before_the_first() {
    assertThat(TimingLines.lines(chart, List.of("Menh", "PhuMau"), 2026))
        .contains("Đại hạn cung Phụ Mẫu: năm 2009–2018 (đã qua)");
    // nominal age 2 is before Mệnh's decade (6-15): no current line
    assertThat(TimingLines.lines(chart, List.of("Menh"), 1995)).isEmpty();
  }

  /** Eval 2026-12-08: "Đại hạn cung Phu Thê: năm 2100–2109" is age 110 and over. */
  @Test
  void decades_starting_past_age_ninety_are_left_out() {
    List<String> all =
        List.of(
            "Menh",
            "PhuMau",
            "PhucDuc",
            "DienTrach",
            "QuanLoc",
            "NoBoc",
            "ThienDi",
            "TatAch",
            "TaiBach",
            "TuTuc",
            "PhuThe",
            "HuynhDe");
    List<String> lines = TimingLines.lines(chart, all, 2026);
    var decade = java.util.regex.Pattern.compile("^Đại hạn cung .*: năm (\\d{4})–");
    long kept = 0;
    for (String line : lines) {
      var m = decade.matcher(line);
      if (m.find()) {
        kept++;
        // nominal age at the decade's first year
        assertThat(Integer.parseInt(m.group(1)) - 1994 + 1).as(line).isLessThanOrEqualTo(90);
      }
    }
    // 11 decades besides Mệnh (ages 16 to 116): those from 96, 106 and 116 go, flow years stay
    assertThat(kept).isEqualTo(8);
    assertThat(lines.stream().filter(l -> l.startsWith("Lưu niên vào cung")).count()).isEqualTo(11);
  }

  @Test
  void can_chi_and_flow_year() {
    assertThat(TimingLines.canChi(2031)).isEqualTo("Tân Hợi");
    assertThat(TimingLines.canChi(2026)).isEqualTo("Bính Ngọ");
    assertThat(TimingLines.canChi(1984)).isEqualTo("Giáp Tý");
    assertThat(TimingLines.flowYear("Wu", 2026)).contains(2026);
    assertThat(TimingLines.flowYear("Si", 2026)).contains(2037);
    assertThat(TimingLines.flowYear("Nope", 2026)).isEmpty();
  }

  /** Manual test 2026-12-13 (FB11): "về lâu dài" showed only the current đại hạn. */
  @Test
  void a_long_range_question_also_gets_the_next_two_decades() {
    List<String> lines = TimingLines.lines(chart, List.of("Menh", "QuanLoc"), 2026, true);

    assertThat(lines)
        .contains(
            "Đại hạn tiếp theo: cung Điền Trạch vô chính diệu; năm 2029–2038",
            "Đại hạn sau nữa: cung Quan Lộc vô chính diệu; năm 2039–2048");
    assertThat(lines.indexOf("Đại hạn tiếp theo: cung Điền Trạch vô chính diệu; năm 2029–2038"))
        .isEqualTo(1);
    // without the long run: only the current one
    assertThat(TimingLines.lines(chart, List.of("Menh", "QuanLoc"), 2026, false))
        .noneMatch(l -> l.startsWith("Đại hạn tiếp theo") || l.startsWith("Đại hạn sau nữa"));
  }

  @Test
  void the_next_decades_stop_before_an_implausible_age() {
    // 2076 is nominal age 83 (Tật Ách 76-85): the next one starts at 86, the one after at 96
    List<String> lines = TimingLines.lines(chart, List.of("Menh"), 2076, true);
    assertThat(lines).anyMatch(l -> l.startsWith("Đại hạn tiếp theo: cung Tài Bạch"));
    assertThat(lines).noneMatch(l -> l.startsWith("Đại hạn sau nữa"));
  }
}
