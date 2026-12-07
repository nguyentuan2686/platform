package dev.platform.reading.core.application.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.reading.core.domain.qa.AnswerLimits;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QaContractTypesTest {

  @Test
  void persisted_answer_sources_keep_their_wire_values() {
    assertThat(AnswerSource.values())
        .extracting(AnswerSource::wire)
        .containsExactly("llm", "extractive", "facts");
    for (AnswerSource source : AnswerSource.values()) {
      assertThat(AnswerSource.fromWire(source.wire())).isEqualTo(source);
    }
    assertThat(AnswerSource.fromWire(null)).isNull();
  }

  @Test
  void constructor_defaults_preserve_refund_and_model_limits() {
    Duration retry = Duration.ofHours(24);
    var defaults = new QaSettings(3, 200, retry);
    assertThat(defaults.consumeRefundGrace()).isEqualTo(Duration.ofMinutes(2));
    assertThat(defaults.freeModelDailyPerSubject()).isEqualTo(10);
    var customGrace = new QaSettings(3, 200, retry, Duration.ofMinutes(5));
    assertThat(customGrace.consumeRefundGrace()).isEqualTo(Duration.ofMinutes(5));
    assertThat(customGrace.freeModelDailyPerSubject()).isEqualTo(10);
  }

  @Test
  void answer_length_limits_keep_their_current_bounds() {
    assertThat(AnswerLimits.values()).extracting(AnswerLimits::min).containsExactly(150, 60, 60);
    assertThat(AnswerLimits.values())
        .extracting(AnswerLimits::max)
        .containsExactly(2000, 1200, 1100);
  }

  @Test
  void account_and_guest_sessions_resolve_to_different_subject_kinds() {
    UUID id = UUID.randomUUID();
    assertThat(new IdentitySubject("guest", id).guest()).isTrue();
    assertThat(new IdentitySubject("account", id).guest()).isFalse();
  }

  @Test
  void billing_reports_conflicts_and_unknown_consumes_without_inventing_a_charge() {
    assertThat(new ConsumeOutcome.Charged("PASS").source()).isEqualTo("PASS");
    assertThat(new ConsumeOutcome.Refused("no_credits").reason()).isEqualTo("no_credits");
    assertThat(RefundOutcome.values())
        .containsExactly(RefundOutcome.REFUNDED, RefundOutcome.NOT_CHARGED);
    assertThat(QaKind.values()).containsExactly(QaKind.PAID, QaKind.FREE);
    assertThat(new FreeQuota(3, 3, 0).remaining()).isZero();
  }

  @Test
  void request_failures_carry_the_field_or_a_machine_readable_reason() {
    assertThatThrownBy(
            () -> {
              throw new QaInvalidRequestException("topic");
            })
        .isInstanceOfSatisfying(
            QaInvalidRequestException.class, error -> assertThat(error.field()).isEqualTo("topic"))
        .hasMessage("Invalid topic");
    assertThatThrownBy(
            () -> {
              throw new QaConflictException("reading_conflict");
            })
        .isInstanceOfSatisfying(
            QaConflictException.class,
            error -> assertThat(error.reason()).isEqualTo("reading_conflict"));
  }
}
