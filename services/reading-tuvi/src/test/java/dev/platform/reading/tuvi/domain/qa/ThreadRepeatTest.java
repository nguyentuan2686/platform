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

  /**
   * Eval 2026-12-08 (fu05.2 "Kể thêm đi"): gemini restated one sentence twice in a row, so the
   * follow-up failed although the rest was new. The repeated sentences are dropped instead.
   */
  @Test
  void without_repeats_drops_only_the_repeated_sentences() {
    String answer =
        "Năm sau tình duyên của con chững lại vì cung Phu Thê gặp Tuần án ngữ. Con nên mở lòng và"
            + " nói rõ điều mình mong muốn với người thương, đừng để lỡ duyên vì ngại ngùng. Người"
            + " con gặp qua bạn bè chung thường hợp tính con hơn.";
    assertThat(ThreadRepeat.withoutRepeats(answer, List.of(EARLIER)))
        .isEqualTo(
            "Năm sau tình duyên của con chững lại vì cung Phu Thê gặp Tuần án ngữ. Người con gặp"
                + " qua bạn bè chung thường hợp tính con hơn.");
    assertThat(ThreadRepeat.withoutRepeats("Câu mới hoàn toàn.", List.of(EARLIER)))
        .isEqualTo("Câu mới hoàn toàn.");
  }

  /**
   * Eval 2026-12-08 (fu05.2 "Kể thêm đi"): one sentence merged two earlier ones in new words; no
   * single earlier sentence held 60% of it, the earlier answer as a whole held 66%.
   */
  @Test
  void a_sentence_merging_two_earlier_ones_is_a_repeat() {
    String earlier =
        "Năm 2027 (năm sau): sức khỏe của con có phần trắc trở, người dễ mệt khi làm quá sức. Tử Vi"
            + " ở Tật Ách thường là dấu sức vóc vững vàng, lúc mệt cũng mau lại sức, nhưng sự hiện"
            + " diện của Tham Lang lại là lời nhắc con chớ ham vui quá đà với tiệc tùng và thức"
            + " khuya. Thêm vào đó, Tuần và Triệt án ngữ khiến nếp sinh hoạt dễ bị ngắt quãng hoặc"
            + " chùng xuống lúc bận rộn.";
    String answer =
        "Tử Vi ở Tật Ách vốn là dấu sức vóc vững vàng, lúc mệt cũng mau lại sức, nhưng Tham Lang"
            + " nhắc con chớ ham vui quá đà hay thức khuya, còn Tuần và Triệt cho thấy nếp sinh"
            + " hoạt đôi khi chùng xuống hoặc bị cắt ngang.";
    assertThat(ThreadRepeat.repeated(answer, List.of(earlier))).isPresent();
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
