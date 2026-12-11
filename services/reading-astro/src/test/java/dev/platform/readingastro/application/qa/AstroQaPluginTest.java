package dev.platform.readingastro.application.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.site.QaSitePlugin.Context;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.readingastro.domain.AstroFacts.Body;
import dev.platform.readingastro.domain.AstroFacts.Natal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AstroQaPluginTest {
  private final AstroQaPlugin plugin =
      new AstroQaPlugin(
          null,
          null,
          key ->
              key.equals("astro:planet=Sun:sign=Aries")
                  ? Optional.of("Bạn có thể chủ động bắt đầu.")
                  : Optional.empty(),
          () -> 1L,
          Clock.systemUTC());

  @Test
  void scope_refuses_unsupported_points_and_unrelated_requests() {
    assertThat(plugin.scope("Pluto trong lá số nói gì?", "vi").refusal())
        .isEqualTo(RefusalReason.INSUFFICIENT);
    assertThat(plugin.scope("Viết cho tôi một bài hát.", "vi").refusal())
        .isEqualTo(RefusalReason.OFF_TOPIC);
  }

  @Test
  void greetings_complaints_and_noise_get_the_chitchat_nudge() {
    for (String q :
        List.of(
            "Lô, đang làm gì đấy",
            "how are you",
            "abc zya",
            "hi hi hi hi hi",
            "chiêm tinh gì mà tào lao thế")) {
      assertThat(plugin.scope(q, "vi").refusal()).as(q).isEqualTo(RefusalReason.CHITCHAT);
    }
    assertThat(plugin.refusal(RefusalReason.CHITCHAT, "TinhCach", "vi"))
        .contains("câu cụ thể", "Mặt Trời", "không bị tính");
    // a complaint that names an area still asks about it
    assertThat(plugin.scope("tình duyên của tôi sao tào lao thế", "vi").refusal()).isNull();
  }

  @Test
  void cung_means_a_sign_but_cung_with_a_grave_accent_does_not() {
    assertThat(plugin.scope("Cung của tôi nói gì?", "vi").refusal()).isNull();
    assertThat(plugin.scope("cung cua toi noi gi", "vi").refusal()).isNull();
    assertThat(plugin.scope("Đi chơi cùng bạn bè có vui không?", "vi").refusal())
        .isEqualTo(RefusalReason.OFF_TOPIC);
  }

  @Test
  void a_follow_up_never_shows_a_passage_the_thread_already_got() {
    var natal =
        new Natal(
            false,
            false,
            "placidus",
            null,
            List.of(new Body("Sun", "Aries", null)),
            null,
            null,
            List.of());
    var context = new Context<>("hash", 2026, new AstroQaPlugin.Facts(natal, null));
    var first =
        plugin.prompt(context, "TinhCach", "Mặt Trời nói gì?", List.of(), QaKind.FREE, false, "vi");
    String shown =
        ((FilterResult.Pass) plugin.filter("E1", first.prompt(), AnswerLimits.FREE, "vi"))
            .cleaned();

    var again =
        plugin.prompt(
            context,
            "TinhCach",
            "Giải thích thêm phần này",
            List.of(new dev.platform.reading.core.domain.qa.Turn("Mặt Trời nói gì?", shown)),
            QaKind.FREE,
            true,
            "vi");

    assertThat(again.usedKeys()).isEmpty();
  }

  @Test
  void only_verified_evidence_can_reach_the_answer() {
    var natal =
        new Natal(
            false,
            false,
            "placidus",
            null,
            List.of(new Body("Sun", "Aries", null)),
            null,
            null,
            List.of());
    var built =
        plugin.prompt(
            new Context<>("hash", 2026, new AstroQaPlugin.Facts(natal, null)),
            "TinhCach",
            "Mặt Trời nói gì?",
            List.of(),
            QaKind.FREE,
            false,
            "vi");

    assertThat(built.usedKeys()).containsExactly("astro:planet=Sun:sign=Aries");
    assertThat(plugin.filter("E1", built.prompt(), AnswerLimits.FREE, "vi"))
        .isInstanceOfSatisfying(
            FilterResult.Pass.class,
            pass ->
                assertThat(pass.cleaned())
                    .contains("Mặt Trời", "Bạch Dương", "Bạn có thể chủ động bắt đầu."));
    assertThat(plugin.filter("E2", built.prompt(), AnswerLimits.FREE, "vi"))
        .isInstanceOf(FilterResult.Reject.class);
    assertThat(
            plugin.filter(
                "E1. Bạn chắc chắn sẽ gặp tai họa.", built.prompt(), AnswerLimits.FREE, "vi"))
        .isInstanceOf(FilterResult.Reject.class);
  }
}
