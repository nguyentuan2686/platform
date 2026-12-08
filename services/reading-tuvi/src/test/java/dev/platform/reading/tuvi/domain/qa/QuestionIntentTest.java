package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import org.junit.jupiter.api.Test;

class QuestionIntentTest {

  private static String primary(String q) {
    return QuestionIntent.detect(q).primary();
  }

  @Test
  void nothing_named_is_none() {
    assertThat(primary("xin chào thầy")).isEqualTo(QuestionIntent.NONE);
    assertThat(primary(null)).isEqualTo(QuestionIntent.NONE);
    assertThat(QuestionIntent.detect("xin chào").palaces()).isEmpty();
  }

  @Test
  void folded_phrases_never_match_accented_words() {
    // "vô duyên" folds to "vo duyen", "chống đối" to "chong doi", "cuối năm" to "cuoi nam"
    assertThat(primary("sao tôi vô duyên thế")).isEqualTo(QuestionIntent.NONE);
    assertThat(primary("chống đối cấp trên")).isEqualTo("promotion");
    assertThat(primary("cuối năm nay ra sao")).isEqualTo(QuestionIntent.NONE);
  }

  @Test
  void teen_code_is_expanded() {
    assertThat(primary("ck e có thương e ko")).isEqualTo("spouse");
    assertThat(primary("e có ny chưa")).isEqualTo("love");
    assertThat(primary("nyc co quay lai k")).isEqualTo("breakup");
  }

  @Test
  void earliest_specific_mention_leads_and_generic_intents_go_last() {
    assertThat(primary("bao giờ tôi lấy chồng và sinh con")).isEqualTo("marriage");
    assertThat(primary("sinh con rồi mới cưới được không")).isEqualTo("children");
    assertThat(primary("lá số của con về tiền bạc")).isEqualTo("money");
    assertThat(QuestionIntent.detect("lá số về tiền bạc").intents())
        .extracting(QuestionIntent.Intent::id)
        .containsExactly("money", "self");
  }

  @Test
  void marriage_is_a_timing_intent_and_palaces_are_distinct() {
    var m = QuestionIntent.detect("cưới vợ rồi có nên chuyển việc không");
    assertThat(m.timing()).isTrue();
    assertThat(m.palaces()).containsExactly("PhuThe", "QuanLoc", "ThienDi");
    assertThat(QuestionIntent.detect("chuyển việc").timing()).isFalse();
  }

  /** Eval 2026-12-08: "công việc" alone named no area, so the chip (Tình duyên) answered it. */
  @Test
  void work_in_general_is_the_career_intent() {
    assertThat(primary("Công việc năm nay có ổn không?")).isEqualTo("career");
    assertThat(primary("cv nam nay co on dinh ko")).isEqualTo("career");
    assertThat(primary("sự nghiệp của tôi về già thế nào")).isEqualTo("career");
    assertThat(QuestionIntent.detect("công việc năm nay").palaces()).containsExactly("QuanLoc");
    // a specific work event still leads
    assertThat(primary("công việc mới có hợp không")).isEqualTo("job_change");
  }

  /** Eval 2026-12-08: a stock loss or a loan is a money question. */
  @Test
  void stocks_and_loans_are_money() {
    assertThat(primary("năm nay tôi bị lỗ chứng khoán, năm sau có gỡ lại được không"))
        .isEqualTo("money");
    assertThat(primary("tôi có nên cho người thân vay tiền không")).isEqualTo("money");
  }

  /** Eval 2026-12-08: "đi làm ăn xa" got no Thiên Di facts. */
  @Test
  void working_far_from_home_reads_thien_di() {
    assertThat(QuestionIntent.detect("Tôi đi làm ăn xa có tốt không?").palaces())
        .contains("ThienDi", "QuanLoc");
  }

  @Test
  void ids_are_unique() {
    assertThat(QuestionIntent.ids()).doesNotHaveDuplicates().doesNotContain(QuestionIntent.NONE);
  }

  @Test
  void intent_form_expands_teen_code_only_as_whole_words() {
    assertThat(QuestionNormalizer.intentForm("Bh ck e về?")).isEqualTo("bao giờ chồng e về");
    assertThat(QuestionNormalizer.intentForm("5k và 10h")).isEqualTo("5k và 10h");
    assertThat(QuestionNormalizer.intentForm("kế hoạch")).isEqualTo("kế hoạch");
  }
}
