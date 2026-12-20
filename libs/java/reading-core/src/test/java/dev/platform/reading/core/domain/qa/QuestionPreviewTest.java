package dev.platform.reading.core.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QuestionPreviewTest {

  @Test
  void a_short_question_is_shown_whole_with_its_spaces_collapsed() {
    assertThat(QuestionPreview.of("  Năm sau   chuyện học\nhành ra sao? "))
        .isEqualTo("Năm sau chuyện học hành ra sao?");
    assertThat(QuestionPreview.of(null)).isEmpty();
    assertThat(QuestionPreview.of("   ")).isEmpty();
  }

  @Test
  void a_long_question_is_cut_on_a_word_boundary_with_an_ellipsis() {
    String question =
        "Năm sau tôi định chuyển sang làm vườn rau sạch ở quê, liệu việc đó có thuận lợi"
            + " và có đủ sống không";
    String preview = QuestionPreview.of(question);

    assertThat(preview).endsWith("…");
    assertThat(preview.codePointCount(0, preview.length())).isLessThanOrEqualTo(60);
    String head = preview.substring(0, preview.length() - 1);
    assertThat(question).startsWith(head);
    // the cut falls between two words, never inside one, and drops the dangling comma
    assertThat(question.charAt(head.length())).isIn(' ', ',');
    assertThat(head).doesNotEndWith(",").doesNotEndWith(" ");
  }

  @Test
  void exactly_sixty_characters_stay_whole() {
    String sixty = "a".repeat(60);
    assertThat(QuestionPreview.of(sixty)).isEqualTo(sixty);
  }

  @Test
  void one_long_word_is_cut_hard_and_emoji_are_never_split() {
    String preview = QuestionPreview.of("x".repeat(58) + "😀😀😀");
    assertThat(preview).isEqualTo("x".repeat(58) + "😀…");
    assertThat(preview.codePointCount(0, preview.length())).isEqualTo(60);
  }
}
