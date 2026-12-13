package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LifeStageGroundingTest {

  static final String ANSWER =
      "Việc riêng của con có nền tốt, càng về trung niên và về già càng vững vàng hơn.";

  @Test
  void a_life_stage_without_a_whole_life_line_or_material_is_ungrounded() {
    String user = "LÁ SỐ:\n- Cung Mệnh: Thiên Cơ (Đắc)\nTƯ LIỆU:\n- Óc tổ chức tốt.\n";

    assertThat(LifeStageGrounding.ungrounded(ANSWER, user)).contains("trung niên");
  }

  @Test
  void a_whole_life_line_grounds_every_stage() {
    String user = "LÁ SỐ:\n- x\n" + PromptBuilder.LIFE + " sự nghiệp của con cả đời đều.\n";

    assertThat(LifeStageGrounding.ungrounded(ANSWER, user)).isEmpty();
  }

  @Test
  void material_that_says_the_stage_grounds_it() {
    String user = "TƯ LIỆU:\n- Trung niên phát đạt, về già an nhàn.\n";

    assertThat(LifeStageGrounding.ungrounded(ANSWER, user)).isEmpty();
    assertThat(LifeStageGrounding.ungrounded("Tuổi già con an nhàn.", user)).contains("tuổi già");
  }

  @Test
  void an_answer_without_a_life_stage_passes() {
    assertThat(LifeStageGrounding.ungrounded("Con cứ vững tâm mà làm.", "")).isEmpty();
    assertThat(LifeStageGrounding.ungrounded(null, null)).isEmpty();
  }
}
