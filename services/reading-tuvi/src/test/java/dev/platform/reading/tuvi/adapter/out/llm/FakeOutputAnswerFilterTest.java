package dev.platform.reading.tuvi.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.application.llm.LlmMessage;
import dev.platform.reading.core.application.llm.LlmRequest;
import dev.platform.reading.core.application.llm.LlmTier;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult.Pass;
import dev.platform.reading.core.domain.qa.FilterResult.Reject;
import dev.platform.reading.tuvi.domain.qa.AnswerFilter;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The real fake provider output against the Task 3 answer filter (brief: fake text passes PAID).
 */
class FakeOutputAnswerFilterTest {

  private static LlmRequest request(String user) {
    return new LlmRequest(
        List.of(
            new LlmMessage(LlmMessage.Role.SYSTEM, "Ta là Lão Thiên Cơ."),
            new LlmMessage(LlmMessage.Role.USER, user)),
        200,
        0.3,
        LlmTier.ANY);
  }

  private static final List<LlmRequest> REQUESTS =
      List.of(
          FakeLlmProviderTest.REQ,
          request("CHỦ ĐỀ: tình duyên\nCÂU HỎI: sao?"),
          request("CÂU HỎI: sao?"),
          request("CHỦ ĐỀ: vận năm\nTƯ LIỆU:\n- Lưu niên ở Mệnh.\nCÂU HỎI: năm nay?"),
          request(FakeLlmProviderTest.TIMING_USER));

  @Test
  void fake_ok_output_passes() {
    for (LlmRequest req : REQUESTS) {
      String text = new FakeLlmProvider(FakeMode.OK).complete(req).text();
      for (AnswerLimits limits : AnswerLimits.values()) {
        assertThat(AnswerFilter.check(text, limits))
            .as(limits + ": " + text)
            .isEqualTo(new Pass(text));
      }
    }
  }

  /** Smoke and full-stack e2e ask follow-ups on the fake provider: they must pass ThreadRepeat. */
  @Test
  void fake_follow_ups_never_repeat_the_thread() {
    FakeLlmProvider fake = new FakeLlmProvider(FakeMode.OK);
    String first = fake.complete(request(FakeLlmProviderTest.TIMING_USER)).text();
    List<String> thread = new java.util.ArrayList<>(List.of(first));
    for (int n = 1; n <= 2; n++) {
      StringBuilder user =
          new StringBuilder(
              FakeLlmProviderTest.TIMING_USER.substring(
                  0, FakeLlmProviderTest.TIMING_USER.indexOf("CÂU HỎI:")));
      user.append("HỘI THOẠI TRƯỚC (...):\n");
      for (String t : thread) {
        user.append("- Con hỏi: còn gì nữa\n- Ta đáp: ").append(t).append('\n');
      }
      user.append("CÂU HỎI:\n<<<\nCon nên chú ý điều gì thêm?\n>>>");
      String text = fake.complete(request(user.toString())).text();
      assertThat(dev.platform.reading.tuvi.domain.qa.ThreadRepeat.repeated(text, thread))
          .as(text)
          .isEmpty();
      assertThat(AnswerFilter.check(text, AnswerLimits.FOLLOW_UP)).isEqualTo(new Pass(text));
      thread.add(text);
    }
  }

  @Test
  void fake_unsafe_output_rejected() {
    for (LlmRequest req : REQUESTS) {
      String text = new FakeLlmProvider(FakeMode.UNSAFE).complete(req).text();
      assertThat(AnswerFilter.check(text, AnswerLimits.PAID)).isEqualTo(new Reject("banned"));
    }
  }
}
