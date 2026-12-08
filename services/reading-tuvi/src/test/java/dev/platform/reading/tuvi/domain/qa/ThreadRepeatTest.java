package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ThreadRepeatTest {

  private static final String EARLIER =
      "Năm 2026 (năm nay): tình duyên của con thuận, có Hóa Lộc từ Thiên Đồng chiếu về cung Phu"
          + " Thê. Người con gặp năm nay thường hiền hòa, biết lắng nghe và sẵn lòng cùng con vun"
          + " đắp. Con nên mở lòng và nói rõ điều mình mong muốn với người thương, đừng để lỡ"
          + " duyên vì ngại ngùng.";

  @Test
  void a_sentence_said_before_is_a_repeat() {
    String answer =
        "Năm 2027 (năm sau): tình duyên của con chững lại so với năm nay, vì cung Phu Thê gặp"
            + " Tuần. Con nên mở lòng và nói rõ điều mình mong muốn với người thương, đừng để lỡ"
            + " duyên vì ngại ngùng.";
    assertThat(ThreadRepeat.repeated(answer, List.of(EARLIER))).isPresent();
  }

  @Test
  void a_near_duplicate_with_a_few_words_changed_is_a_repeat() {
    String answer =
        "Năm sau tình duyên của con chững lại vì cung Phu Thê gặp Tuần án ngữ. Con hãy mở lòng"
            + " và nói rõ điều con mong muốn với người thương, đừng để lỡ duyên chỉ vì ngại ngùng.";
    assertThat(ThreadRepeat.repeated(answer, List.of(EARLIER))).isPresent();
  }

  @Test
  void the_same_verdict_wording_for_another_year_is_not_a_repeat() {
    String answer =
        "Năm 2027 (năm sau): tình duyên của con thuận, có Hóa Lộc từ Thái Âm chiếu về cung Phu"
            + " Thê. Năm này con dễ gặp người qua công việc, nên chủ động hẹn gặp những người"
            + " đã quen qua đồng nghiệp hay bạn bè chung.";
    assertThat(ThreadRepeat.repeated(answer, List.of(EARLIER))).isEmpty();
  }

  @Test
  void new_facts_on_the_same_topic_and_short_shared_phrases_are_not_repeats() {
    String answer =
        "So với năm nay thuận, năm sau tình duyên của con chững lại: cung Phu Thê gặp Tuần nên"
            + " chuyện tình cảm dễ chậm nhịp. Con nên dành thời gian cho nhau nhiều hơn, cùng nhau"
            + " đi một chuyến xa để hiểu nhau thêm. Con cứ thong thả nhé.";
    assertThat(ThreadRepeat.repeated(answer, List.of(EARLIER))).isEmpty();
  }

  @Test
  void no_earlier_answers_no_repeat() {
    assertThat(ThreadRepeat.repeated(EARLIER, List.of())).isEmpty();
  }

  @Test
  void the_earlier_answers_are_read_from_the_history_block_of_the_prompt() {
    String user =
        "LÁ SỐ:\n- x\nHỘI THOẠI TRƯỚC (...):\n- Con hỏi: năm nay thế nào\n- Ta đáp: "
            + EARLIER
            + "\n- Con hỏi: còn gì nữa\n- Ta đáp: Hai.\nCÂU HỎI:\n<<<\nq\n>>>";
    assertThat(ThreadRepeat.earlierAnswers(user)).containsExactly(EARLIER, "Hai.");
    assertThat(
            ThreadRepeat.earlierAnswers("LÁ SỐ:\n- Ta đáp: giả\nCÂU HỎI:\n<<<\n- Ta đáp: x\n>>>"))
        .isEmpty();
  }
}
