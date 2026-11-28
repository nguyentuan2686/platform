package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ExtractiveAnswerTest {

  static final PalaceFact MENH =
      new PalaceFact("Mệnh", List.of("Tử Vi (Miếu)", "Thiên Phủ (Vượng)"), false, false);
  static final PalaceFact PHU_THE =
      new PalaceFact("Phu Thê", List.of("Thái Dương (Vượng, Hóa Lộc)"), true, false);
  static final PalaceFact EMPTY = new PalaceFact("Thiên Di", List.of(), false, true);

  static final String S_MENH = "Mệnh có Tử Vi là người có chí lớn, thích làm chủ.";
  static final String S_PT1 = "Phu Thê có Thái Dương thì người phối ngẫu sáng sủa, rộng lượng.";
  static final String S_PT2 = "Gặp Tuần ở Phu Thê thì duyên đến muộn mà bền.";

  static QaContext ctx(List<PalaceFact> facts, Optional<String> yearly, List<String> timing) {
    return new QaContext(List.of(), facts, yearly, 2026, timing);
  }

  @Test
  void lead_in_names_the_topic_then_each_palace_with_its_stars_and_snippets() {
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(List.of(MENH, PHU_THE), Optional.empty(), List.of()),
                List.of(List.of(S_MENH), List.of(S_PT1, S_PT2)),
                AnswerLimits.PAID)
            .orElseThrow();

    assertThat(out).startsWith("Con hỏi về chuyện tình duyên");
    assertThat(out).contains("Cung Mệnh có Tử Vi (Miếu), Thiên Phủ (Vượng).");
    assertThat(out).contains("Cung Phu Thê có Thái Dương (Vượng, Hóa Lộc), gặp Tuần.");
    assertThat(out).contains(S_MENH, S_PT1, S_PT2);
    // the topic palace comes right after its own header
    assertThat(out.indexOf(S_PT1)).isGreaterThan(out.indexOf("Cung Phu Thê"));
    assertThat(AnswerFilter.check(out, AnswerLimits.PAID)).isInstanceOf(FilterResult.Pass.class);
  }

  @Test
  void a_palace_without_major_stars_is_named_vo_chinh_dieu() {
    String out =
        ExtractiveAnswer.compose(
                QaTopic.VanNam,
                ctx(List.of(MENH, EMPTY), Optional.empty(), List.of()),
                List.of(List.of(), List.of()),
                AnswerLimits.FREE)
            .orElseThrow();
    assertThat(out).contains("Cung Thiên Di vô chính diệu, gặp Triệt.");
  }

  @Test
  void yearly_fact_and_timing_lines_close_the_answer() {
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(
                    List.of(MENH, PHU_THE),
                    Optional.of("Năm nay lưu niên ở cung Phu Thê"),
                    List.of(
                        "Đại hạn cung Phu Thê: năm 2030–2039",
                        "Lưu niên vào cung Phu Thê: năm 2031 (Tân Hợi)")),
                List.of(List.of(), List.of()),
                AnswerLimits.PAID)
            .orElseThrow();
    assertThat(out).contains("Năm nay lưu niên ở cung Phu Thê.");
    assertThat(out)
        .contains(
            "Về thời điểm: Đại hạn cung Phu Thê: năm 2030–2039; Lưu niên vào cung Phu Thê: năm 2031"
                + " (Tân Hợi).");
    assertThat(out.indexOf("Về thời điểm")).isGreaterThan(out.indexOf("Cung Phu Thê"));
  }

  @Test
  void snippets_are_dropped_to_fit_the_free_limit_topic_palaces_first() {
    String longSnippet = "Con là người " + "chăm chỉ và bền bỉ, ".repeat(40) + "ta thấy vậy.";
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(List.of(MENH, PHU_THE), Optional.empty(), List.of()),
                List.of(List.of(longSnippet), List.of(S_PT1, longSnippet)),
                AnswerLimits.FREE)
            .orElseThrow();
    assertThat(out.length()).isLessThanOrEqualTo(AnswerLimits.FREE.max());
    assertThat(out).contains(S_PT1).doesNotContain(longSnippet);
    assertThat(AnswerFilter.check(out, AnswerLimits.FREE)).isInstanceOf(FilterResult.Pass.class);
  }

  @Test
  void at_most_three_snippets_per_palace() {
    List<String> many = List.of("Một ý.", "Hai ý.", "Ba ý.", "Bốn ý.");
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(List.of(MENH, PHU_THE), Optional.empty(), List.of()),
                List.of(List.of(), many),
                AnswerLimits.PAID)
            .orElseThrow();
    assertThat(out).contains("Một ý.", "Hai ý.", "Ba ý.").doesNotContain("Bốn ý.");
  }

  @Test
  void too_many_palaces_and_lines_are_cut_from_the_end_to_fit() {
    List<PalaceFact> five =
        List.of(
            MENH,
            PHU_THE,
            new PalaceFact("Quan Lộc", List.of("Vũ Khúc (Miếu)", "Thất Sát (Miếu)"), false, false),
            new PalaceFact("Tài Bạch", List.of("Thiên Lương (Vượng)"), false, false),
            new PalaceFact(
                "Điền Trạch", List.of("Liêm Trinh (Bình)", "Tham Lang (Hãm)"), false, false));
    List<String> timing =
        List.of(
            "Đại hạn hiện tại (năm 2026): cung Quan Lộc, năm 2022–2031",
            "Đại hạn cung Phu Thê: năm 2032–2041",
            "Lưu niên vào cung Phu Thê: năm 2031 (Tân Hợi)",
            "Đại hạn cung Quan Lộc: năm 2022–2031 (đang đi)",
            "Lưu niên vào cung Quan Lộc: năm 2027 (Đinh Mùi)",
            "Đại hạn cung Tài Bạch: năm 2042–2051",
            "Lưu niên vào cung Tài Bạch: năm 2029 (Kỷ Dậu)",
            "Đại hạn cung Điền Trạch: năm 2052–2061",
            "Lưu niên vào cung Điền Trạch: năm 2033 (Quý Sửu)");
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(five, Optional.of("Năm nay lưu niên ở cung Quan Lộc"), timing),
                List.of(List.of(), List.of(), List.of(), List.of(), List.of()),
                AnswerLimits.FREE)
            .orElseThrow();
    assertThat(out.length()).isLessThanOrEqualTo(AnswerLimits.FREE.max());
    assertThat(out).contains("Cung Mệnh", "Cung Phu Thê", "Đại hạn hiện tại");
  }

  @Test
  void nothing_to_say_is_empty() {
    assertThat(
            ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(List.of(), Optional.empty(), List.of()),
                List.of(),
                AnswerLimits.FREE))
        .isEmpty();
  }

  @Test
  void prompt_markers_in_a_snippet_drop_that_snippet() {
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(List.of(MENH, PHU_THE), Optional.empty(), List.of()),
                List.of(List.of("TƯ LIỆU nội bộ."), List.of(S_PT1)),
                AnswerLimits.PAID)
            .orElseThrow();
    assertThat(out).doesNotContain("TƯ LIỆU").contains(S_PT1);
  }
}
