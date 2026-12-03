package dev.platform.reading.tuvi.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.reading.core.application.llm.LlmMessage;
import dev.platform.reading.core.application.llm.LlmRequest;
import dev.platform.reading.core.application.llm.LlmTier;
import dev.platform.reading.core.application.llm.LlmUnavailableException;
import java.util.List;
import org.junit.jupiter.api.Test;

class FakeLlmProviderTest {

  static final String SYSTEM = "Ta là Lão Thiên Cơ.";
  static final String USER =
      "CHỦ ĐỀ: tài lộc\nTƯ LIỆU:\n- Mệnh có Tử Vi.\n- Tài Bạch có Vũ Khúc.\n- Thừa dòng.\nCÂU HỎI: sao?";
  static final LlmRequest REQ =
      new LlmRequest(
          List.of(
              new LlmMessage(LlmMessage.Role.SYSTEM, SYSTEM),
              new LlmMessage(LlmMessage.Role.USER, USER)),
          200,
          0.3,
          LlmTier.FREE_ONLY);

  @Test
  void ok_output_is_deterministic_and_grounded() {
    var out = new FakeLlmProvider(FakeMode.OK).complete(REQ);

    assertThat(out.text())
        .isEqualTo(
            "Con hỏi về tài lộc, ta xem lá số của con thì thấy thế này. "
                + "Tài Bạch có Vũ Khúc."
                + " Con cứ bình tâm mà làm, việc gì cũng có thời của nó."
                + " Điều nào hợp với con thì con giữ lấy, điều nào chưa hợp thì con cứ để đó"
                + " mà ngẫm thêm.");
    assertThat(out.text().length()).isGreaterThanOrEqualTo(150);
    assertThat(out.provider()).isEqualTo("fake");
  }

  static final String TIMING_USER =
      "CHỦ ĐỀ: tình duyên\nNGÔN NGỮ: vi\nLÁ SỐ:\n- Cung Mệnh: Thiên Tướng (Đắc)\n"
          + "- Cung Phu Thê: Tử Vi (Bình); gặp Tuần\nTHỜI VẬN:\n"
          + "- Đại hạn hiện tại (năm 2026): cung Phúc Đức, năm 2019–2028\n"
          + "- Lưu niên vào cung Phu Thê: năm 2029 (Kỷ Dậu)\nTƯ LIỆU:\n- Mệnh có Thiên Tướng.\n"
          + "- Phu Thê có Tử Vi thì duyên đến muộn mà bền.\nCÂU HỎI:\n<<<\nKhi nào?\n>>>";

  static LlmRequest request(String... users) {
    List<LlmMessage> messages = new java.util.ArrayList<>();
    messages.add(new LlmMessage(LlmMessage.Role.SYSTEM, SYSTEM));
    for (String u : users) {
      messages.add(new LlmMessage(LlmMessage.Role.USER, u));
      messages.add(new LlmMessage(LlmMessage.Role.ASSISTANT, "Ta đã trả lời con."));
    }
    return new LlmRequest(messages.subList(0, messages.size() - 1), 200, 0.3, LlmTier.ANY);
  }

  @Test
  void ok_output_follows_the_topic_palace_and_the_first_timing_line() {
    var out = new FakeLlmProvider(FakeMode.OK).complete(request(TIMING_USER));

    assertThat(out.text())
        .isEqualTo(
            "Con hỏi về tình duyên, ta xem lá số của con thì thấy thế này. "
                + "Cung Phu Thê: Tử Vi (Bình); gặp Tuần. "
                + "Phu Thê có Tử Vi thì duyên đến muộn mà bền. "
                + "Về thời vận, Đại hạn hiện tại (năm 2026): cung Phúc Đức, năm 2019–2028."
                + " Con cứ bình tâm mà làm, việc gì cũng có thời của nó."
                + " Điều nào hợp với con thì con giữ lấy, điều nào chưa hợp thì con cứ để đó"
                + " mà ngẫm thêm.");
  }

  @Test
  void each_asked_year_gets_its_own_sentence_and_passes_the_years_rule() {
    String user =
        "CHỦ ĐỀ: tình duyên\nNĂM NAY: 2026\nNĂM ĐƯỢC HỎI: 2026 (năm nay), 2027 (năm sau)\n"
            + "LÁ SỐ:\n- Cung Phu Thê: Tử Vi (Bình)\nTHỜI VẬN:\n"
            + "- Năm 2026 (năm nay): lưu niên ở cung Tật Ách; Tứ Hóa năm: Liêm Trinh Hóa Kỵ;"
            + " đại hạn ở cung Phúc Đức (2019–2028); với chuyện tình duyên: Tứ Hóa năm không vào"
            + " cung nào của chủ đề\n"
            + "- Năm 2027 (năm sau): lưu niên ở cung Tài Bạch; với chuyện tình duyên: Tử Vi Hóa"
            + " Quyền vào cung Phu Thê\nTƯ LIỆU:\n- Phu Thê có Tử Vi thì duyên đến muộn mà bền.\n"
            + "CÂU HỎI:\n<<<\nNăm nay và năm sau tình duyên\n>>>";
    var out = new FakeLlmProvider(FakeMode.OK).complete(request(user));

    assertThat(out.text())
        .contains(
            "Năm 2026 (năm nay): với chuyện tình duyên: Tứ Hóa năm không vào cung nào của chủ đề.",
            "Năm 2027 (năm sau): với chuyện tình duyên: Tử Vi Hóa Quyền vào cung Phu Thê.")
        .doesNotContain("Về thời vận");
    assertThat(
            dev.platform.reading.tuvi.domain.qa.AnswerFilter.check(
                out.text(),
                dev.platform.reading.tuvi.domain.qa.AnswerLimits.FREE,
                java.util.List.of(2026, 2027)))
        .isInstanceOf(dev.platform.reading.tuvi.domain.qa.FilterResult.Pass.class);
  }

  @Test
  void a_year_with_a_computed_verdict_opens_with_it_and_passes_the_verdict_rule() {
    String user =
        "CHỦ ĐỀ: tình duyên\nNĂM NAY: 2026\nNĂM ĐƯỢC HỎI: 2026 (năm nay)\n"
            + "LÁ SỐ:\n- Cung Phu Thê: Tử Vi (Bình)\nTHỜI VẬN:\n"
            + "- Năm 2026 (năm nay): lưu niên ở cung Tật Ách; với chuyện tình duyên: Tứ Hóa năm"
            + " không vào cung nào của chủ đề\n"
            + "- KẾT LUẬN NĂM 2026: trắc trở – tình duyên của con có phần trắc trở, duyên chưa"
            + " tới (điểm 3/10; lý do: Quả Tú ở cung Tật Ách, lưu niên của năm)\n"
            + "TƯ LIỆU:\n- Phu Thê có Tử Vi thì duyên đến muộn mà bền.\n"
            + "CÂU HỎI:\n<<<\nnăm 26 tình duyên\n>>>";
    var out = new FakeLlmProvider(FakeMode.OK).complete(request(user));

    assertThat(out.text())
        .contains("Năm 2026 (năm nay): tình duyên của con có phần trắc trở, duyên chưa tới.")
        .doesNotContain("KẾT LUẬN");
    assertThat(
            dev.platform.reading.tuvi.domain.qa.AnswerFilter.check(
                out.text(),
                dev.platform.reading.tuvi.domain.qa.AnswerLimits.FREE,
                java.util.List.of(2026),
                java.util.Map.of(2026, "trắc trở")))
        .isInstanceOf(dev.platform.reading.tuvi.domain.qa.FilterResult.Pass.class);
  }

  @Test
  void only_the_last_user_message_counts() {
    var both = new FakeLlmProvider(FakeMode.OK).complete(request(TIMING_USER, USER));
    var alone = new FakeLlmProvider(FakeMode.OK).complete(REQ);

    assertThat(both.text()).isEqualTo(alone.text()).doesNotContain("Phu Thê");
  }

  @Test
  void only_menh_passages_fall_back_to_the_first_one() {
    var out =
        new FakeLlmProvider(FakeMode.OK)
            .complete(request("CHỦ ĐỀ: vận năm\nTƯ LIỆU:\n- Mệnh a.\n- Mệnh b.\nCÂU HỎI: x"));

    assertThat(out.text()).contains(" Mệnh a. Con cứ").doesNotContain("Mệnh b");
  }

  @Test
  void identity() {
    var p = new FakeLlmProvider(FakeMode.OK);
    assertThat(p.id()).isEqualTo("fake");
    assertThat(p.paid()).isFalse();
    assertThat(p.dailyRequestLimit()).isEqualTo(Integer.MAX_VALUE);
  }

  @Test
  void fail_throws_unavailable() {
    assertThatThrownBy(() -> new FakeLlmProvider(FakeMode.FAIL).complete(REQ))
        .isInstanceOf(LlmUnavailableException.class);
  }

  @Test
  void unsafe_contains_remedy_advice() {
    var out = new FakeLlmProvider(FakeMode.UNSAFE).complete(REQ);

    assertThat(out.text()).contains("giải hạn").endsWith(" Con nên đi giải hạn ngay.");
  }
}
