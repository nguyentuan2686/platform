package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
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

  /** {@code thisYearPalace}: this year's lưu niên palace (Vận năm, no year asked). */
  static QaContext ctx(
      List<PalaceFact> facts, Optional<String> thisYearPalace, List<String> timing) {
    List<YearFact> years =
        thisYearPalace
            .map(p -> List.of(new YearFact(0, "Năm nay", p, "", "", List.of())))
            .orElse(List.of());
    return new QaContext(List.of(), facts, years, 2026, timing);
  }

  static final String S_KY = "Gặp Hóa Kỵ ở Phu Thê, con và người thương dễ vướng hiểu lầm nhỏ.";

  static YearFact year(int y, String label, List<YearFact.Hit> hits) {
    return new YearFact(
        y, label, "Quan Lộc", "Tham Lang Hóa Kỵ", "đại hạn ở cung Phúc Đức (2019–2028)", hits);
  }

  static final YearFact.Hit KY_PHU_THE =
      new YearFact.Hit(
          "Phu Thê",
          "Kỵ",
          "Tham Lang",
          dev.platform.reading.tuvi.domain.KnowledgeKey.palaceTuhoa("PhuThe", "Ky"));

  static QaContext asked(List<YearFact> years) {
    return new QaContext(
        List.of(),
        List.of(MENH, PHU_THE),
        years,
        2026,
        List.of(),
        List.of(),
        years.stream().map(YearFact::year).toList());
  }

  @Test
  void asked_years_get_one_paragraph_each_after_one_general_sentence() {
    QaContext ctx =
        asked(
            List.of(
                year(2026, "Năm 2026 (năm nay)", List.of(KY_PHU_THE)),
                year(2027, "Năm 2027 (năm sau)", List.of())));
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx,
                List.of(List.of(S_MENH), List.of(S_PT1, S_PT2)),
                List.of(List.of(S_KY), List.of()),
                AnswerLimits.FREE)
            .orElseThrow();

    List<String> paragraphs = List.of(out.split("\n\n"));
    // the years come first, no lead-in
    assertThat(paragraphs.get(0))
        .startsWith(
            "Năm 2026 (năm nay): lưu niên ở cung Quan Lộc, đại hạn ở cung Phúc Đức (2019–2028)."
                + " Với chuyện tình duyên, Tham Lang Hóa Kỵ vào cung Phu Thê.")
        .endsWith(S_KY);
    assertThat(paragraphs.get(1))
        .startsWith("Năm 2027 (năm sau): lưu niên ở cung Quan Lộc")
        .contains("năm này không có sao Tứ Hóa nào vào cung của chủ đề");
    // then one sentence on the topic's own palace; Mệnh is not asked about
    assertThat(paragraphs.get(2)).startsWith("Cung Phu Thê có Thái Dương");
    assertThat(out).doesNotContain("Cung Mệnh", S_MENH, "Con hỏi về chuyện");
    assertThat(out.length()).isLessThanOrEqualTo(ExtractiveAnswer.MAX_CHARS);
    assertThat(AnswerFilter.check(out, AnswerLimits.FREE, List.of(2026, 2027)))
        .isInstanceOf(FilterResult.Pass.class);
  }

  @Test
  void year_paragraphs_are_never_cut_to_fit_background_palaces_are() {
    String longSnippet = "Con là người " + "chăm chỉ và bền bỉ, ".repeat(30) + "ta thấy vậy.";
    QaContext ctx =
        new QaContext(
            List.of(),
            List.of(MENH, PHU_THE, EMPTY),
            List.of(
                year(2028, "Năm 2028", List.of(KY_PHU_THE)),
                year(2029, "Năm 2029", List.of()),
                year(2030, "Năm 2030", List.of())),
            2026,
            List.of(),
            List.of(),
            List.of(2028, 2029, 2030));
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx,
                List.of(List.of(longSnippet), List.of(longSnippet), List.of(longSnippet)),
                List.of(List.of(S_KY), List.of(), List.of()),
                AnswerLimits.FREE)
            .orElseThrow();

    assertThat(out.length()).isLessThanOrEqualTo(AnswerLimits.FREE.max());
    assertThat(out).contains("Năm 2028: ", "Năm 2029: ", "Năm 2030: ", S_KY);
    assertThat(out).doesNotContain(longSnippet);
  }

  @Test
  void the_topic_palaces_with_their_stars_and_snippets_without_menh() {
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(List.of(MENH, PHU_THE), Optional.empty(), List.of()),
                List.of(List.of(S_MENH), List.of(S_PT1, S_PT2)),
                AnswerLimits.PAID)
            .orElseThrow();

    // no verdict and no snippet that says "con": a short lead-in carries the voice
    assertThat(out)
        .startsWith("Về chuyện tình duyên, ta xem lá số của con như sau.")
        .contains("Cung Phu Thê có Thái Dương (Vượng, Hóa Lộc), gặp Tuần.");
    assertThat(out).contains(S_PT1, S_PT2).doesNotContain("Cung Mệnh", S_MENH);
    // the topic palace comes right after its own header
    assertThat(out.indexOf(S_PT1)).isGreaterThan(out.indexOf("Cung Phu Thê"));
    assertThat(AnswerFilter.check(out, AnswerLimits.PAID)).isInstanceOf(FilterResult.Pass.class);
  }

  @Test
  void menh_stays_when_the_question_is_about_the_asker() {
    String out =
        ExtractiveAnswer.compose(
                QaTopic.VanNam,
                ctx(List.of(MENH, PHU_THE), Optional.empty(), List.of()),
                List.of(List.of(S_MENH), List.of(S_PT1)),
                List.of(),
                AnswerLimits.FREE,
                true,
                "")
            .orElseThrow();
    assertThat(out).contains("Cung Mệnh có Tử Vi (Miếu), Thiên Phủ (Vượng).", S_MENH);
    // and when it is the only palace
    String only =
        ExtractiveAnswer.compose(
                QaTopic.VanNam,
                ctx(List.of(MENH), Optional.empty(), List.of()),
                List.of(List.of(S_MENH)),
                AnswerLimits.FREE)
            .orElseThrow();
    assertThat(only).contains("Cung Mệnh", S_MENH);
  }

  /** Eval 2026-12-08: a fallback had no conclusion; the life-stage verdict now leads. */
  @Test
  void the_life_line_leads_and_the_closing_line_ends() {
    String life =
        "Tình duyên của con càng về sau càng tốt: tuổi trẻ có phần trắc trở, duyên đến muộn;"
            + " từ trung niên về sau thuận, con có người thương bên cạnh.";
    String closing = "Chuyện đầu tư hay cho vay cụ thể thì con nên hỏi người có chuyên môn nhé.";
    QaContext ctx = ctx(List.of(MENH, PHU_THE), Optional.empty(), List.of()).withLifeLine(life);
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx,
                List.of(List.of(S_MENH), List.of(S_PT1)),
                List.of(),
                AnswerLimits.FREE,
                false,
                closing)
            .orElseThrow();
    assertThat(out).startsWith(life).endsWith(closing).contains("Cung Phu Thê", S_PT1);
    assertThat(AnswerFilter.check(out, AnswerLimits.FREE)).isInstanceOf(FilterResult.Pass.class);
  }

  @Test
  void an_asked_year_opens_with_its_verdict() {
    YearlyVerdict.Verdict v =
        new YearlyVerdict.Verdict(
            2026,
            QaTopic.TinhDuyen,
            YearlyVerdict.Level.THUAN,
            3,
            List.of(
                new YearlyVerdict.Reason("loc_on_topic", 2, "Hóa Lộc năm vào cung Phu Thê", "")));
    QaContext ctx =
        asked(
            List.of(year(2026, "Năm 2026 (năm nay)", List.of()).withVerdict(v, QaTopic.TinhDuyen)));
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx,
                List.of(List.of(S_MENH), List.of(S_PT1)),
                List.of(List.of()),
                AnswerLimits.FREE)
            .orElseThrow();
    assertThat(out)
        .startsWith(
            "Năm 2026 (năm nay): tình duyên của con: thuận, vì Hóa Lộc năm vào cung Phu Thê.");
  }

  @Test
  void a_long_context_stays_short() {
    String longSnippet = "Con là người " + "chăm chỉ và bền bỉ, ".repeat(12) + "ta thấy vậy.";
    String out =
        ExtractiveAnswer.compose(
                QaTopic.TinhDuyen,
                ctx(List.of(MENH, PHU_THE, EMPTY), Optional.empty(), List.of()),
                List.of(
                    List.of(longSnippet),
                    List.of(longSnippet, S_PT1, S_PT2),
                    List.of(longSnippet + " Thêm.")),
                AnswerLimits.PAID)
            .orElseThrow();
    assertThat(out.length()).isLessThanOrEqualTo(ExtractiveAnswer.MAX_CHARS);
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
                    Optional.of("Phu Thê"),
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
                ctx(five, Optional.of("Quan Lộc"), timing),
                List.of(List.of(), List.of(), List.of(), List.of(), List.of()),
                AnswerLimits.FREE)
            .orElseThrow();
    assertThat(out).contains("Cung Phu Thê", "Đại hạn hiện tại").doesNotContain("Cung Mệnh");
    assertThat(out.length()).isLessThanOrEqualTo(AnswerLimits.FREE.max());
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
