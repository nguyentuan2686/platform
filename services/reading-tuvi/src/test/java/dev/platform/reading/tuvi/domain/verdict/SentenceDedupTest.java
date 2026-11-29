package dev.platform.reading.tuvi.domain.verdict;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SentenceDedupTest {

  @Test
  void a_sentence_already_said_is_dropped_wherever_it_comes_again() {
    String text =
        "Năm 2026: tình duyên ở mức bình. Con cứ mở lòng.\n\nNăm 2027: vẫn bình. Con cứ  mở lòng."
            + " Con cứ bình tâm mà làm.";

    assertThat(SentenceDedup.text(text))
        .isEqualTo(
            "Năm 2026: tình duyên ở mức bình. Con cứ mở lòng.\n\nNăm 2027: vẫn bình. Con cứ bình"
                + " tâm mà làm.");
  }

  @Test
  void case_spacing_and_the_final_stop_do_not_make_a_sentence_new() {
    assertThat(SentenceDedup.text("Con cứ mở lòng từ từ. con cứ mở  lòng từ từ!"))
        .isEqualTo("Con cứ mở lòng từ từ.");
  }

  @Test
  void a_paragraph_left_empty_goes_with_its_blank_line() {
    assertThat(
            SentenceDedup.text("Câu một của con đây.\n\nCâu một của con đây.\n\nCâu hai đây con."))
        .isEqualTo("Câu một của con đây.\n\nCâu hai đây con.");
  }

  @Test
  void across_lines_a_repeated_sentence_is_dropped_and_an_emptied_line_removed() {
    List<String> lines =
        List.of(
            "Tài Bạch là cung tiền bạc của con.",
            "Tiền bạc của con cả đời đều đều. Tài Bạch là cung tiền bạc của con.",
            "Tài Bạch là cung tiền bạc của con.");

    assertThat(SentenceDedup.lines(lines, new java.util.HashSet<>()))
        .containsExactly("Tài Bạch là cung tiền bạc của con.", "Tiền bạc của con cả đời đều đều.");
  }

  @Test
  void numbers_and_short_fragments_are_not_split_or_dropped() {
    assertThat(SentenceDedup.text("Năm 2026. Năm 2026. Tỷ lệ 1.5 lần nhé con."))
        .isEqualTo("Năm 2026. Năm 2026. Tỷ lệ 1.5 lần nhé con.");
  }
}
