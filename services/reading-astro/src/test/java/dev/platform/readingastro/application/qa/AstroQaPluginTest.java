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
