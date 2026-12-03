package dev.platform.reading.tuvi.application.phrasing;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.application.llm.AllProvidersExhaustedException;
import dev.platform.reading.core.application.llm.LlmCompletion;
import dev.platform.reading.core.application.llm.LlmMessage;
import dev.platform.reading.core.application.llm.LlmRequest;
import dev.platform.reading.core.application.llm.LlmTier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LlmPhrasingTest {

  final List<LlmRequest> requests = new ArrayList<>();
  String reply = "";

  final LlmPhrasing phrasing =
      new LlmPhrasing(
          r -> {
            requests.add(r);
            return new LlmCompletion(reply, "scripted", 10, 10);
          });

  static PhrasingItem tai() {
    return new PhrasingItem(
        "TaiBach",
        "tài lộc",
        List.of(
            "tuổi trẻ: 5/10, bình",
            "trung niên: 7/10, thuận",
            "xu hướng: càng về sau càng tốt",
            "sự kiện lá số: Liêm Trinh Hóa Lộc ở cung Nô Bộc"),
        "Tài lộc của con càng về sau càng tốt: tuổi trẻ ở mức bình, đủ ăn; trung niên thuận.",
        List.of("bình", "thuận"),
        Set.of("Thái Dương", "Phu Thê"));
  }

  @Test
  void the_prompt_holds_only_the_computed_facts_and_the_draft() {
    reply = "[TaiBach] Ta xem thì tài lộc của con tuổi trẻ ở mức bình, càng về sau càng thuận.";

    phrasing.phrase(List.of(tai()));

    LlmRequest r = requests.getFirst();
    assertThat(r.tier()).isEqualTo(LlmTier.FREE_ONLY);
    assertThat(r.messages())
        .extracting(LlmMessage::role)
        .containsExactly(LlmMessage.Role.SYSTEM, LlmMessage.Role.USER);
    assertThat(r.messages().get(1).content())
        .isEqualTo(
            "[TaiBach] tài lộc\n"
                + "- tuổi trẻ: 5/10, bình\n"
                + "- trung niên: 7/10, thuận\n"
                + "- xu hướng: càng về sau càng tốt\n"
                + "- sự kiện lá số: Liêm Trinh Hóa Lộc ở cung Nô Bộc\n"
                + "BẢN NHÁP: Tài lộc của con càng về sau càng tốt: tuổi trẻ ở mức bình, đủ ăn;"
                + " trung niên thuận.\n"
                + "TỪ PHẢI GIỮ: bình, thuận");
    assertThat(r.messages().getFirst().content())
        .contains(
            "chỉ dùng điều có trong mục",
            "không nêu con số điểm",
            "[mã mục]",
            "không nêu số tuổi hay khoảng tuổi",
            "\"có thể gặp hạn\" kèm đúng mức nhẹ, trung bình hay khá nặng",
            "không tự viết cách vượt qua hạn");
  }

  static PhrasingItem heavy() {
    return new PhrasingItem(
        "TatAch",
        "sức khỏe",
        List.of("tuổi trẻ: 6/10, bình", "về già: 1/10, nhiều trắc trở, có thể gặp hạn khá nặng"),
        "Sức khỏe của con về sau có phần chững lại: tuổi trẻ ở mức bình, đều; về già có thể gặp"
            + " hạn khá nặng, sức lực dễ hao.",
        List.of("bình", "hạn khá nặng"),
        Set.of("hạn nhẹ", "hạn trung bình", "vượt qua"));
  }

  @Test
  void an_answer_that_keeps_the_han_and_names_no_age_is_used() {
    reply =
        "[TatAch] Ta xem sức khỏe của con tuổi trẻ ở mức bình, về già có thể gặp hạn khá nặng, sức"
            + " lực dễ hao.";

    assertThat(phrasing.phrase(List.of(heavy())).texts()).containsKey("TatAch");
  }

  @Test
  void an_answer_that_names_ages_drops_or_softens_the_han_or_invents_a_way_past_it_is_refused() {
    for (String bad :
        List.of(
            "[TatAch] Sức khỏe của con từ 56 đến 85 tuổi ở mức bình rồi có thể gặp hạn khá nặng.",
            "[TatAch] Sức khỏe của con khoảng 36–55 ở mức bình, về già có thể gặp hạn khá nặng.",
            "[TatAch] Sức khỏe của con tuổi trẻ ở mức bình, về già yếu hơn.",
            "[TatAch] Sức khỏe của con ở mức bình, về già có thể gặp hạn khá nặng, hạn nhẹ thôi.",
            "[TatAch] Sức khỏe của con ở mức bình, về già có thể gặp hạn nặng, sức lực dễ hao.",
            "[TatAch] Sức khỏe của con ở mức bình, về già có thể gặp hạn khá nặng; vượt qua được thì"
                + " khỏe lại.")) {
      reply = bad;

      assertThat(phrasing.phrase(List.of(heavy())).texts()).as(bad).isEmpty();
    }
  }

  @Test
  void an_answer_that_keeps_the_levels_and_names_nothing_new_is_used() {
    reply =
        "Đây:\n[TaiBach] Ta xem thì tài lộc của con tuổi trẻ ở mức bình, càng về sau càng thuận.";

    Phrased p = phrasing.phrase(List.of(tai()));

    assertThat(p.settled()).isTrue();
    assertThat(p.texts())
        .containsEntry(
            "TaiBach", "Ta xem thì tài lộc của con tuổi trẻ ở mức bình, càng về sau càng thuận.");
  }

  @Test
  void an_answer_that_drops_a_level_names_an_unlisted_star_or_cites_a_score_is_refused() {
    for (String bad :
        List.of(
            "[TaiBach] Tài lộc của con càng về sau càng thuận.",
            "[TaiBach] Tài lộc của con bình rồi thuận, nhờ Thái Dương chiếu.",
            "[TaiBach] Tài lộc của con bình (5/10) rồi thuận.",
            "[TaiBach] Tài lộc của con bình rồi thuận, con nên đầu tư chứng khoán.")) {
      reply = bad;

      Phrased p = phrasing.phrase(List.of(tai()));

      assertThat(p.texts()).as(bad).isEmpty();
      assertThat(p.settled()).as(bad).isTrue();
    }
  }

  @Test
  void no_model_reachable_leaves_every_item_to_the_template_and_is_not_settled() {
    LlmPhrasing down =
        new LlmPhrasing(
            r -> {
              throw new AllProvidersExhaustedException();
            });

    Phrased p = down.phrase(List.of(tai()));

    assertThat(p.texts()).isEmpty();
    assertThat(p.settled()).isFalse();
  }

  @Test
  void nothing_to_phrase_calls_no_model() {
    assertThat(phrasing.phrase(List.of()).settled()).isTrue();
    assertThat(requests).isEmpty();
  }
}
