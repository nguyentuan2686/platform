package dev.platform.reading.core.application.qa;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.platform.reading.core.application.qa.QaRegenerationPort.Regeneration;
import dev.platform.reading.core.domain.qa.RefusalReason;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QaRetryUseCaseTest {

  private static final Instant NOW = Instant.parse("2026-11-28T00:00:00Z");
  private static final Duration WINDOW = Duration.ofHours(24);
  private final QaRepositoryPort repo = mock(QaRepositoryPort.class);
  private final QaRegenerationPort regeneration = mock(QaRegenerationPort.class);
  private final RefundClient refund = mock(RefundClient.class);
  private final QaRetryUseCase retry =
      new QaRetryUseCase(
          repo,
          regeneration,
          refund,
          new QaSettings(3, 500, WINDOW),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void recovers_stale_rows_before_trying_due_work() {
    QaReading free = reading(QaKind.FREE);
    QaReading paid = reading(QaKind.PAID);
    UUID declined = UUID.randomUUID();
    Instant stale = NOW.minus(QaRetryUseCase.STALE);
    when(repo.requeueStalePending(stale, NOW, WINDOW)).thenReturn(1);
    when(repo.unrefundedRefusals(stale, QaRetryUseCase.RECOVERY_BATCH))
        .thenReturn(List.of(declined));
    when(repo.staleUncharged(
            NOW.minus(QaRetryUseCase.UNCHARGED_STALE), QaRetryUseCase.RECOVERY_BATCH))
        .thenReturn(List.of(free, paid));
    when(repo.markRefundPending(declined, "refund_unrecorded")).thenReturn(true);
    when(repo.markFailed(free.id(), "stale")).thenReturn(true);
    when(repo.markRefundPending(paid.id(), "consume_unknown")).thenReturn(true);

    retry.runOnce();

    var order = org.mockito.Mockito.inOrder(repo);
    order.verify(repo).markRefundPending(declined, "refund_unrecorded");
    order.verify(repo).markFailed(free.id(), "stale");
    order.verify(repo).markRefundPending(paid.id(), "consume_unknown");
    order.verify(repo).claimNextDue(eq(NOW), eq(NOW.plus(QaRetryUseCase.CLAIM_LEASE)), any());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"answered", "settled", "declined", "missing", "failed", "exception", "expired"})
  void regeneration_outcomes_respect_the_claim_and_retry_window(String state) {
    QaReading reading = reading(QaKind.PAID);
    Instant until = state.equals("expired") ? NOW : NOW.plusSeconds(30);
    claimDue(reading.withRetry(1, NOW, until, null));
    if (state.equals("exception")) {
      when(regeneration.regenerate(eq(reading.id()), any()))
          .thenThrow(new IllegalStateException("fixture"));
    } else if (!state.equals("expired")) {
      Regeneration result =
          switch (state) {
            case "answered" -> new Regeneration.Answered("provider");
            case "settled" -> new Regeneration.Settled();
            case "declined" -> new Regeneration.Declined(RefusalReason.OFF_TOPIC, "provider");
            case "missing" -> new Regeneration.NoPrompt();
            default -> new Regeneration.Failed(QaRetryUseCase.ALL_EXHAUSTED);
          };
      when(regeneration.regenerate(eq(reading.id()), any())).thenReturn(result);
    }
    when(repo.markRetryingClaimed(eq(reading.id()), any(), eq(2), eq(until), eq(until), any()))
        .thenReturn(true);

    retry.runOnce();

    switch (state) {
      case "declined" ->
          verify(repo).markRefundPendingClaimed(eq(reading.id()), any(), eq("declined:OFF_TOPIC"));
      case "missing" ->
          verify(repo).markRefundPendingClaimed(eq(reading.id()), any(), eq("no_prompt"));
      case "failed", "exception" -> {
        String code = state.equals("failed") ? QaRetryUseCase.ALL_EXHAUSTED : "internal";
        verify(repo)
            .markRetryingClaimed(eq(reading.id()), any(), eq(2), eq(until), eq(until), eq(code));
      }
      case "expired" -> {
        verify(regeneration, never()).regenerate(any(), any());
        verify(repo).markRefundPendingClaimed(eq(reading.id()), any(), eq("retry_window_elapsed"));
      }
      default -> {
        verify(regeneration).regenerate(eq(reading.id()), any());
        verify(repo, never()).markRefundPendingClaimed(any(), any(), any());
      }
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void refunds_only_the_claimed_row(boolean charged) {
    QaReading reading = reading(QaKind.PAID);
    when(repo.claimNextRefund(eq(NOW), eq(NOW.plus(QaRetryUseCase.REFUND_LEASE)), any()))
        .thenReturn(Optional.of(reading), Optional.empty());
    when(refund.apply(reading.id()))
        .thenReturn(charged ? RefundOutcome.REFUNDED : RefundOutcome.NOT_CHARGED);
    when(repo.markRefunded(eq(reading.id()), any(), eq(NOW))).thenReturn(true);
    when(repo.markFailedClaimed(eq(reading.id()), any(), eq("refund:not_charged")))
        .thenReturn(true);

    retry.runOnce();

    verify(refund).apply(reading.id());
    if (charged) {
      verify(repo).markRefunded(eq(reading.id()), any(), eq(NOW));
    } else {
      verify(repo).markFailedClaimed(eq(reading.id()), any(), eq("refund:not_charged"));
    }
  }

  private void claimDue(QaReading reading) {
    when(repo.claimNextDue(eq(NOW), eq(NOW.plus(QaRetryUseCase.CLAIM_LEASE)), any()))
        .thenReturn(Optional.of(reading), Optional.empty());
  }

  private QaReading reading(QaKind kind) {
    return QaReading.create(
        UUID.randomUUID(),
        new IdentitySubject("account", UUID.randomUUID()),
        kind,
        "compatibility",
        "en",
        "hash",
        QaStatus.PENDING,
        null,
        NOW.minusSeconds(10));
  }

  private interface RefundClient extends Function<UUID, RefundOutcome> {}
}
