package dev.platform.reading.core.application.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.platform.llm.application.LlmGateway;
import dev.platform.llm.domain.AllProvidersExhaustedException;
import dev.platform.llm.domain.LlmCompletion;
import dev.platform.reading.core.application.site.QaSitePlugin;
import dev.platform.reading.core.application.site.QaSitePlugin.Context;
import dev.platform.reading.core.application.site.QaSitePlugin.Decline;
import dev.platform.reading.core.application.site.QaSitePlugin.Fallback;
import dev.platform.reading.core.application.site.QaSitePlugin.PromptData;
import dev.platform.reading.core.application.site.QaSitePlugin.Scope;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.GuardResult;
import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.core.domain.qa.Turn;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class QaPipelineTest {

  private static final String LANG = "en";
  private static final String TOPIC = "compatibility";
  private static final String QUESTION = "What should I reflect on?";
  private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");
  private static final byte[] ENC = {1};

  private final UUID id = UUID.randomUUID();
  private final IdentitySubject subject = new IdentitySubject("account", UUID.randomUUID());
  private final IdentityPort identity = mock(IdentityPort.class);
  private final LlmGateway gateway = mock(LlmGateway.class);
  private final QaRepositoryPort repo = mock(QaRepositoryPort.class);
  private final QaStore store = mock(QaStore.class);
  private final QaAnswerCachePort cache = mock(QaAnswerCachePort.class);
  private final TestSite site = mock(TestSite.class);
  private final QaTextCipherPort cipher = mock(QaTextCipherPort.class);
  private final QaSettings settings = new QaSettings(3, 100, Duration.ofHours(24));
  private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  private final QaPipeline<String> pipeline =
      new QaPipeline<>(
          identity, site, gateway, repo, store, cache, cipher, clock, settings, QaMetricsPort.NOOP);

  @BeforeEach
  void setUp() {
    when(site.supportsLanguage(LANG)).thenReturn(true);
    when(site.supportsTopic(TOPIC)).thenReturn(true);
    when(site.quotaZone()).thenReturn(ZoneOffset.UTC);
    when(site.guard(any(), eq(LANG))).thenAnswer(call -> new GuardResult.Ok(call.getArgument(0)));
    when(site.cleanQuestion(any())).thenAnswer(call -> call.getArgument(0));
    when(site.normalizeForCache(any())).thenAnswer(call -> call.getArgument(0));
    when(site.scope(any(), eq(LANG))).thenReturn(new Scope("in_scope", null, false));
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), any()))
        .thenReturn(new Context<>("chart", 2026, "facts"));
    when(site.prompt(any(), eq(TOPIC), any(), any(), any(), eq(false), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(site.filter(any(), any(), any(), eq(LANG))).thenReturn(new FilterResult.Pass("answer"));
    when(identity.whoAmI("token")).thenReturn(subject);
    when(identity.consume(subject.id(), id, TOPIC))
        .thenReturn(new ConsumeOutcome.Charged("CREDIT"));
    when(repo.markCharged(id, "CREDIT")).thenReturn(true);
    when(identity.refund(id)).thenReturn(RefundOutcome.REFUNDED);
    when(store.insert(any(), any())).thenReturn(true);
    when(store.answer(eq(id), eq(0), any(), any(), any(), eq(NOW))).thenReturn(true);
    when(cipher.encrypt(any(), any())).thenReturn(ENC);
  }

  @Test
  void refusal_avoids_chart_credit_and_model() {
    when(site.guard(QUESTION, LANG)).thenReturn(new GuardResult.Refused(RefusalReason.OFF_TOPIC));
    assertThat(pipeline.prepare(command(QaKind.PAID, QUESTION)))
        .isInstanceOf(Prepared.Immediate.class);
    verify(site, never()).prepare(any(), any(), any(), any(), any());
    verify(identity, never()).consume(any(), any(), any());
    verifyNoInteractions(gateway);
  }

  @Test
  void an_eval_capture_records_the_prompt_then_each_raw_model_output() {
    QaCapturePort capture = mock(QaCapturePort.class);
    QaPipeline<String> captured =
        new QaPipeline<>(
            identity,
            site,
            gateway,
            repo,
            store,
            cache,
            cipher,
            clock,
            settings,
            QaMetricsPort.NOOP,
            capture);
    when(gateway.complete(any())).thenReturn(new LlmCompletion("raw answer", "model", 1, 1));
    var job = (Prepared.Job) captured.prepare(command(QaKind.PAID, QUESTION));
    captured.generate(job);

    var order = inOrder(capture, gateway);
    order.verify(capture).capture(id, 0, job.prompt(), null, null);
    order.verify(gateway).complete(any());
    order.verify(capture).capture(id, 0, job.prompt(), "raw answer", "model");
  }

  @Test
  void upstream_failure_during_prepare_precedes_the_charge() {
    when(site.prepare("token", TOPIC, QUESTION, LANG, SubjectChoice.SELF_AUTO_OFF))
        .thenThrow(new IllegalStateException("chart"));
    assertThatThrownBy(() -> pipeline.prepare(command(QaKind.PAID, QUESTION)))
        .isInstanceOf(IllegalStateException.class);
    verify(identity, never()).consume(any(), any(), any());
    verifyNoInteractions(gateway);
  }

  @Test
  void sends_the_scrubbed_prompt_after_charging_once() {
    String question = QUESTION + " a@b.vn 0912 345 678";
    when(gateway.complete(any())).thenReturn(new LlmCompletion("answer", "model", 1, 1));
    var job = (Prepared.Job) pipeline.prepare(command(QaKind.PAID, question));
    assertThat(pipeline.generate(job)).isInstanceOf(QaOutcome.Answered.class);

    var order = inOrder(site, identity, gateway);
    order.verify(site).prepare(eq("token"), eq(TOPIC), any(), eq(LANG), any());
    order.verify(identity).consume(subject.id(), id, TOPIC);
    order.verify(gateway).complete(any());
    verify(identity, times(1)).consume(subject.id(), id, TOPIC);
    var prompt = ArgumentCaptor.forClass(String.class);
    verify(site)
        .prompt(
            any(),
            eq(TOPIC),
            prompt.capture(),
            eq(List.of()),
            eq(QaKind.PAID),
            eq(false),
            eq(LANG));
    assertThat(prompt.getValue()).contains(QUESTION).doesNotContain("a@b.vn", "0912", "345 678");
    assertThat(job.prompt().messages().getFirst().content()).isEqualTo(prompt.getValue());
  }

  @Test
  void an_admin_question_takes_the_paid_path_and_the_reading_is_marked_admin() {
    when(identity.consume(subject.id(), id, TOPIC))
        .thenReturn(new ConsumeOutcome.Charged(QaReading.ADMIN_SOURCE));
    when(repo.markCharged(id, QaReading.ADMIN_SOURCE)).thenReturn(true);
    when(gateway.complete(any())).thenReturn(new LlmCompletion("answer", "model", 1, 1));

    var job = (Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION));

    assertThat(job.followUpsLeft()).isEqualTo(2);
    assertThat(pipeline.generate(job)).isInstanceOf(QaOutcome.Answered.class);
    // the free quota and its global cap are never consulted; the charge goes through identity
    verify(store, never()).insertFree(any(), any(), any(), any());
    verify(identity, times(1)).consume(subject.id(), id, TOPIC);
    verify(repo).markCharged(id, "ADMIN");
    verify(gateway, times(1)).complete(any());
  }

  @Test
  void a_reading_is_admin_only_when_identity_answered_admin() {
    QaReading created =
        QaReading.create(
            id, subject, QaKind.PAID, TOPIC, LANG, "hash", QaStatus.PENDING, null, NOW);
    assertThat(created.admin()).isFalse();
    assertThat(withSource(created, "ADMIN").admin()).isTrue();
    assertThat(withSource(created, "CREDIT").admin()).isFalse();
    assertThat(withSource(created, "PASS").admin()).isFalse();
  }

  private static QaReading withSource(QaReading r, String source) {
    return new QaReading(
        r.id(),
        r.subjectKind(),
        r.subjectId(),
        r.kind(),
        r.topicKey(),
        r.lang(),
        r.chartHash(),
        r.status(),
        r.refusalReason(),
        source,
        r.attempts(),
        r.nextAttemptAt(),
        r.retryUntil(),
        r.lastError(),
        r.createdAt(),
        r.answeredAt(),
        r.refundedAt(),
        r.answerSource());
  }

  @Test
  void exhausted_paid_reading_is_refunded_by_the_retry_job_once() {
    when(gateway.complete(any())).thenThrow(new AllProvidersExhaustedException());
    when(repo.markRetrying(eq(id), eq(1), any(), any(), eq("all_providers_exhausted")))
        .thenReturn(true);
    assertThat(pipeline.generate((Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION))))
        .isInstanceOf(QaOutcome.Queued.class);
    verify(identity, never()).refund(id);

    var reading =
        QaReading.create(
            id,
            subject,
            QaKind.PAID,
            TOPIC,
            LANG,
            "chart",
            QaStatus.RETRYING,
            null,
            NOW.minus(settings.retryWindow()));
    var status = new AtomicReference<>(QaStatus.RETRYING);
    when(repo.claimNextDue(any(), any(), any()))
        .thenAnswer(
            call -> status.get() == QaStatus.RETRYING ? Optional.of(reading) : Optional.empty());
    when(repo.markRefundPendingClaimed(eq(id), any(), eq("retry_window_elapsed")))
        .thenAnswer(call -> status.compareAndSet(QaStatus.RETRYING, QaStatus.REFUND_PENDING));
    when(repo.claimNextRefund(any(), any(), any()))
        .thenAnswer(
            call ->
                status.get() == QaStatus.REFUND_PENDING
                    ? Optional.of(reading.withStatus(QaStatus.REFUND_PENDING))
                    : Optional.empty());
    when(repo.markRefunded(eq(id), any(), eq(NOW)))
        .thenAnswer(call -> status.compareAndSet(QaStatus.REFUND_PENDING, QaStatus.REFUNDED));
    var worker = new QaRetryUseCase(repo, pipeline::regenerate, identity::refund, settings, clock);
    worker.runOnce();
    worker.runOnce();
    assertThat(status.get()).isEqualTo(QaStatus.REFUNDED);
    verify(repo).markRefundPendingClaimed(eq(id), any(), eq("retry_window_elapsed"));
    verify(identity, times(1)).refund(id);
  }

  @Test
  void rejects_the_model_twice_then_stores_and_refunds_a_paid_fallback() {
    var fallback = new Fallback("documented answer", AnswerSource.EXTRACTIVE);
    when(site.prompt(any(), eq(TOPIC), eq(QUESTION), any(), eq(QaKind.PAID), eq(false), eq(LANG)))
        .thenReturn(echo(QUESTION, fallback));
    when(gateway.complete(any())).thenReturn(new LlmCompletion("bad", "model", 1, 1));
    when(site.filter(any(), any(), any(), eq(LANG)))
        .thenReturn(new FilterResult.Reject("unsupported"));
    when(store.answer(id, 0, ENC, "extractive", List.of(), NOW, AnswerSource.EXTRACTIVE))
        .thenReturn(true);
    var result =
        (QaOutcome.Answered)
            pipeline.generate((Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION)));
    assertThat(result.text()).isEqualTo(fallback.text());
    assertThat(result.source()).isEqualTo(fallback.source());
    verify(gateway, times(2)).complete(any());
    var order = inOrder(store, identity);
    order.verify(store).answer(id, 0, ENC, "extractive", List.of(), NOW, AnswerSource.EXTRACTIVE);
    order.verify(identity).refund(id);
  }

  @Test
  void exhausted_free_quota_is_a_conflict_without_charge_or_model() {
    when(store.insertFree(any(), any(), eq(settings), eq(NOW)))
        .thenThrow(new QaConflictException("free_quota"));
    assertThatThrownBy(() -> pipeline.prepare(command(QaKind.FREE, QUESTION)))
        .isInstanceOfSatisfying(
            QaConflictException.class, e -> assertThat(e.reason()).isEqualTo("free_quota"));
    verify(identity, never()).consume(any(), any(), any());
    verifyNoInteractions(gateway);
  }

  private AskCommand command(QaKind kind, String question) {
    return new AskCommand("token", id, kind, TOPIC, question, LANG);
  }

  @Test
  void refuses_an_out_of_scope_question_before_chart_lookup() {
    when(site.scope(QUESTION, LANG)).thenReturn(new Scope("out", RefusalReason.OFF_TOPIC, false));
    var result = (Prepared.Immediate) pipeline.prepare(command(QaKind.PAID, QUESTION));
    assertThat(result.outcome()).isInstanceOf(QaOutcome.Refused.class);
    verify(site, never()).prepare(any(), any(), any(), any(), any());
    verify(identity, never()).consume(any(), any(), any());
  }

  @Test
  void a_guest_or_deleted_reading_id_cannot_get_a_paid_answer() {
    when(identity.whoAmI("token")).thenReturn(new IdentitySubject("guest", UUID.randomUUID()));
    assertThatThrownBy(() -> pipeline.prepare(command(QaKind.PAID, QUESTION)))
        .isInstanceOf(AccountRequiredException.class);
    when(identity.whoAmI("token")).thenReturn(subject);
    when(repo.deletedPaid(id)).thenReturn(true);
    assertThatThrownBy(() -> pipeline.prepare(command(QaKind.PAID, QUESTION)))
        .isInstanceOfSatisfying(
            QaConflictException.class, e -> assertThat(e.reason()).isEqualTo("reading_conflict"));
    verify(identity, never()).consume(any(), any(), any());
  }

  @Test
  void retries_an_uncertain_charge_after_the_compensation_grace() {
    var timeout = new IllegalStateException("identity timeout");
    when(identity.consume(subject.id(), id, TOPIC)).thenThrow(timeout);
    assertThatThrownBy(() -> pipeline.prepare(command(QaKind.PAID, QUESTION))).isSameAs(timeout);
    verify(repo)
        .markRefundPending(id, "consume_unavailable", NOW.plus(settings.consumeRefundGrace()));
    verify(identity, never()).refund(id);
    verifyNoInteractions(gateway);
  }

  @Test
  void a_refused_charge_discards_the_unpaid_row() {
    when(identity.consume(subject.id(), id, TOPIC)).thenReturn(new ConsumeOutcome.Refused("empty"));
    assertThatThrownBy(() -> pipeline.prepare(command(QaKind.PAID, QUESTION)))
        .isInstanceOfSatisfying(
            QaConflictException.class, e -> assertThat(e.reason()).isEqualTo("empty"));
    verify(repo).deleteUncharged(id);
    verifyNoInteractions(gateway);
  }

  @Test
  void compensates_a_successful_charge_when_the_row_has_moved_on() {
    when(repo.markCharged(id, "CREDIT")).thenReturn(false);
    assertThatThrownBy(() -> pipeline.prepare(command(QaKind.PAID, QUESTION)))
        .isInstanceOfSatisfying(
            QaConflictException.class,
            e -> assertThat(e.reason()).isEqualTo("reading_in_progress"));
    verify(identity).refund(id);
    verifyNoInteractions(gateway);
  }

  @Test
  void free_cache_hit_never_calls_or_counts_the_model() {
    when(store.insertFree(any(), any(), eq(settings), eq(NOW)))
        .thenReturn(QaStore.FreeInsert.INSERTED);
    var job = (Prepared.Job) pipeline.prepare(command(QaKind.FREE, QUESTION));
    when(cache.find(job.cacheKey())).thenReturn(Optional.of(ENC));
    when(cipher.decrypt(job.cacheKey(), ENC)).thenReturn("cached");
    assertThat(((QaOutcome.Answered) pipeline.generate(job)).text()).isEqualTo("cached");
    verifyNoInteractions(gateway);
    verify(repo, never()).markModelCalled(id);
    verify(identity, never()).consume(any(), any(), any());
  }

  @Test
  void temporary_model_failure_on_free_reading_does_not_schedule_a_paid_retry() {
    when(store.insertFree(any(), any(), eq(settings), eq(NOW)))
        .thenReturn(QaStore.FreeInsert.INSERTED);
    when(gateway.complete(any())).thenThrow(new AllProvidersExhaustedException());
    when(repo.markFailed(id, "all_providers_exhausted")).thenReturn(true);
    var job = (Prepared.Job) pipeline.prepare(command(QaKind.FREE, QUESTION));
    assertThat(pipeline.generate(job)).isInstanceOf(QaOutcome.Busy.class);
    verify(repo, never()).markRetrying(any(), eq(1), any(), any(), any());
    verify(identity, never()).refund(id);
  }

  @Test
  void model_decline_refunds_a_paid_reading_and_does_not_store_the_sentinel() {
    when(gateway.complete(any())).thenReturn(new LlmCompletion("SENTINEL", "model", 1, 1));
    when(site.sentinel("SENTINEL", LANG))
        .thenReturn(Optional.of(new Decline(RefusalReason.OFF_TOPIC, "off_topic")));
    when(repo.markRefused(id, RefusalReason.OFF_TOPIC)).thenReturn(true);
    var job = (Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION));
    assertThat(((QaOutcome.Refused) pipeline.generate(job)).reason())
        .isEqualTo(RefusalReason.OFF_TOPIC);
    verify(repo).recordRefund(id, NOW);
    verify(identity).refund(id);
    verify(store, never()).answer(any(), eq(0), any(), any(), any(), any());
  }

  @Test
  void a_failed_immediate_refund_remains_owed() {
    when(gateway.complete(any())).thenReturn(new LlmCompletion("SENTINEL", "model", 1, 1));
    when(site.sentinel("SENTINEL", LANG))
        .thenReturn(Optional.of(new Decline(RefusalReason.INSUFFICIENT, "insufficient")));
    when(repo.markRefused(id, RefusalReason.INSUFFICIENT)).thenReturn(true);
    when(identity.refund(id)).thenThrow(new IllegalStateException("identity"));
    when(repo.markRefundPending(id, "refund_unavailable")).thenReturn(true);
    assertThat(pipeline.generate((Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION))))
        .isInstanceOf(QaOutcome.Refused.class);
    verify(repo).markRefundPending(id, "refund_unavailable");
    verify(repo, never()).recordRefund(any(), any());
  }

  @Test
  void replay_and_history_never_recharge_an_extractive_answer() {
    QaReading row = reading(QaStatus.REFUNDED).withAnswerSource(AnswerSource.EXTRACTIVE);
    when(repo.find(id)).thenReturn(Optional.of(row));
    when(repo.messages(id)).thenReturn(List.of(message(0, id, ENC)));
    when(repo.listBySubject(eq(subject.id()), eq(50)))
        .thenReturn(List.of(new QaRepositoryPort.Listed(row, 0)));
    when(cipher.decrypt(id + ":0", ENC)).thenReturn("saved");
    var replay = (Prepared.Immediate) pipeline.prepare(command(QaKind.PAID, QUESTION));
    assertThat(((QaOutcome.Answered) replay.outcome()).text()).isEqualTo("saved");
    assertThat(pipeline.list("token").getFirst().status()).isEqualTo(QaStatus.ANSWERED);
    var detail = pipeline.get("token", id);
    assertThat(detail.status()).isEqualTo(QaStatus.ANSWERED);
    assertThat(detail.messages().getFirst().answer()).isEqualTo("saved");
    assertThat(pipeline.freeQuota("token").remaining()).isEqualTo(settings.freeDailyPerSubject());
    pipeline.deleteAll("token");
    verify(store).deleteAll(subject.id());
    verify(identity, never()).consume(any(), any(), any());
  }

  @Test
  void followup_scrubs_the_users_prior_question_and_preserves_the_filtered_answer() {
    UUID followUp = UUID.randomUUID();
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.ANSWERED)));
    byte[] earlierAnswer = {2};
    when(cipher.decrypt(id + ":0", ENC)).thenReturn("original a@b.vn");
    when(cipher.decrypt(id + ":0", earlierAnswer)).thenReturn("old answer 5/10/2026");
    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), isNull(), any()))
        .thenReturn(new QaStore.FollowUpSlot.Reserved(1, List.of(message(0, id, earlierAnswer))));
    when(site.prompt(any(), eq(TOPIC), eq(QUESTION), any(), eq(QaKind.PAID), eq(true), eq(LANG)))
        .thenAnswer(
            call -> {
              List<Turn> history = call.getArgument(3);
              assertThat(history.getFirst().question())
                  .contains("original")
                  .doesNotContain("a@b.vn");
              assertThat(history.getFirst().answer()).isEqualTo("old answer 5/10/2026");
              return echo(QUESTION, null);
            });
    var job =
        (Prepared.Job)
            pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));
    assertThat(job.seq()).isEqualTo(1);
    assertThat(job.cacheKey()).isNull();
    verify(identity, never()).consume(any(), any(), any());
  }

  @Test
  void claimed_regeneration_uses_the_encrypted_prompt_and_never_charges_again() {
    UUID claim = UUID.randomUUID();
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.RETRYING)));
    assertThat(pipeline.regenerate(id, claim))
        .isInstanceOf(QaRegenerationPort.Regeneration.NoPrompt.class);
    when(repo.messages(id))
        .thenReturn(
            List.of(new QaRepositoryPort.StoredMessage(id, 0, id, ENC, null, ENC, NOW, null)));
    when(cipher.decrypt(id + ":0:prompt", ENC))
        .thenReturn(PromptCodec.encode(echo(QUESTION, null).prompt()));
    when(gateway.complete(any())).thenReturn(new LlmCompletion("answer", "model", 1, 1));
    when(store.answerClaimed(id, claim, ENC, "model", NOW)).thenReturn(true);
    assertThat(pipeline.regenerate(id, claim))
        .isEqualTo(new QaRegenerationPort.Regeneration.Answered("model"));
    verify(store).answerClaimed(id, claim, ENC, "model", NOW);
    verifyNoInteractions(identity);
  }

  @Test
  void the_answered_topic_is_used_for_the_chart_prompt_charge_and_stored_reading() {
    String named = "career";
    when(site.answeredTopic(TOPIC, QUESTION, LANG)).thenReturn(named);
    when(site.supportsTopic(named)).thenReturn(true);
    when(site.prepare(eq("token"), eq(named), any(), eq(LANG), any()))
        .thenReturn(new Context<>("chart", 2026, "facts"));
    when(site.prompt(any(), eq(named), any(), any(), any(), eq(false), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(identity.consume(subject.id(), id, named))
        .thenReturn(new ConsumeOutcome.Charged("CREDIT"));

    var job = (Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION));

    assertThat(job.topicKey()).isEqualTo(named);
    var stored = ArgumentCaptor.forClass(QaReading.class);
    verify(store).insert(stored.capture(), any());
    assertThat(stored.getValue().topicKey()).isEqualTo(named);
    verify(identity, times(1)).consume(subject.id(), id, named);
    verify(identity, never()).consume(subject.id(), id, TOPIC);
  }

  @Test
  void an_unsupported_or_missing_answered_topic_keeps_the_chip() {
    when(site.answeredTopic(TOPIC, QUESTION, LANG)).thenReturn("nope");
    assertThat(((Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION))).topicKey())
        .isEqualTo(TOPIC);
  }

  @Test
  void a_free_reading_takes_follow_ups_only_when_the_site_allows_them() {
    UUID followUp = UUID.randomUUID();
    QaReading free =
        QaReading.create(
            id, subject, QaKind.FREE, TOPIC, LANG, "chart", QaStatus.ANSWERED, null, NOW);
    when(repo.find(id)).thenReturn(Optional.of(free));
    var cmd = new FollowUpCommand("token", id, followUp, QUESTION, LANG);
    assertThatThrownBy(() -> pipeline.prepareFollowUp(cmd))
        .isInstanceOf(QaConflictException.class)
        .hasMessage("Q&A conflict: reading_not_answered");

    when(site.freeFollowUps()).thenReturn(true);
    when(site.prompt(any(), eq(TOPIC), any(), any(), eq(QaKind.FREE), eq(true), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), eq(settings), eq(NOW)))
        .thenReturn(new QaStore.FollowUpSlot.Reserved(1, List.of()));
    var job = (Prepared.Job) pipeline.prepareFollowUp(cmd);
    assertThat(job.followUpsLeft()).isEqualTo(1);

    // a model call is recorded for the free abuse limit, even when the follow-up is declined
    when(gateway.complete(any())).thenReturn(new LlmCompletion("answer", "model", 1, 1));
    when(store.answer(eq(id), eq(1), any(), any(), any(), eq(NOW))).thenReturn(true);
    assertThat(pipeline.generate(job)).isInstanceOf(QaOutcome.Answered.class);
    verify(repo).recordFreeFollowUpCall(id, NOW);

    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), eq(settings), eq(NOW)))
        .thenReturn(new QaStore.FollowUpSlot.Busy());
    var busy = (Prepared.Immediate) pipeline.prepareFollowUp(cmd);
    assertThat(busy.outcome()).isInstanceOf(QaOutcome.Busy.class);
    verify(identity, never()).consume(any(), any(), any());
  }

  @Test
  void a_follow_up_naming_another_area_is_prepared_and_prompted_under_that_topic() {
    // local test 2026-12-08: "thế sức khỏe năm sau" after a love answer kept the love verdict in
    // the prompt, so the filter rejected the (correct) health answer twice
    UUID followUp = UUID.randomUUID();
    String named = "career";
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.ANSWERED)));
    when(site.answeredTopic(TOPIC, QUESTION, LANG)).thenReturn(named);
    when(site.supportsTopic(named)).thenReturn(true);
    when(site.prepare(eq("token"), eq(named), any(), eq(LANG), any()))
        .thenReturn(new Context<>("chart", 2026, "facts"));
    when(site.prompt(any(), eq(named), any(), any(), any(), eq(true), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), isNull(), eq(NOW)))
        .thenReturn(new QaStore.FollowUpSlot.Reserved(1, List.of()));

    var job =
        (Prepared.Job)
            pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));

    assertThat(job.topicKey()).isEqualTo(named);
    verify(site).prompt(any(), eq(named), eq(QUESTION), any(), any(), eq(true), eq(LANG));
    verify(site, never()).prepare(any(), eq(TOPIC), any(), any(), any());
  }

  @Test
  void a_follow_up_naming_no_area_keeps_the_reading_topic() {
    UUID followUp = UUID.randomUUID();
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.ANSWERED)));
    when(site.prompt(any(), eq(TOPIC), any(), any(), any(), eq(true), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), isNull(), eq(NOW)))
        .thenReturn(new QaStore.FollowUpSlot.Reserved(1, List.of()));

    var job =
        (Prepared.Job)
            pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));

    assertThat(job.topicKey()).isEqualTo(TOPIC);
  }

  @Test
  void a_follow_up_naming_no_area_keeps_the_topic_an_earlier_follow_up_moved_to() {
    UUID followUp = UUID.randomUUID();
    String named = "career";
    byte[] q1 = {7};
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.ANSWERED)));
    when(repo.messages(id))
        .thenReturn(
            List.of(
                new QaRepositoryPort.StoredMessage(id, 1, id, q1, ENC, null, NOW, NOW),
                message(0, id, ENC)));
    when(cipher.decrypt(id + ":1", q1)).thenReturn("And my career?");
    when(site.answeredTopic(TOPIC, "And my career?", LANG)).thenReturn(named);
    when(site.supportsTopic(named)).thenReturn(true);
    when(site.prepare(eq("token"), eq(named), any(), eq(LANG), any()))
        .thenReturn(new Context<>("chart", 2026, "facts"));
    when(site.prompt(any(), eq(named), any(), any(), any(), eq(true), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), isNull(), eq(NOW)))
        .thenReturn(new QaStore.FollowUpSlot.Reserved(2, List.of()));

    var job =
        (Prepared.Job)
            pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));

    assertThat(job.topicKey()).isEqualTo(named);
  }

  @Test
  void a_follow_up_the_filter_rejects_twice_asks_to_retry_and_frees_its_slot() {
    UUID followUp = UUID.randomUUID();
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.ANSWERED)));
    when(site.prompt(any(), eq(TOPIC), any(), any(), any(), eq(true), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), isNull(), eq(NOW)))
        .thenReturn(new QaStore.FollowUpSlot.Reserved(1, List.of()));
    when(site.frame(QaSitePlugin.Frame.RETRY, LANG)).thenReturn("ask again");
    when(gateway.complete(any())).thenReturn(new LlmCompletion("answer", "model", 1, 1));
    when(site.filter(any(), any(), any(), eq(LANG))).thenReturn(new FilterResult.Reject("verdict"));
    when(repo.deleteUnansweredMessage(id, 1)).thenReturn(true);
    var job =
        (Prepared.Job)
            pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));

    assertThat(pipeline.generate(job))
        .isEqualTo(new QaOutcome.Busy("ask again", QaOutcome.Busy.Reason.RETRY));
    verify(repo).deleteUnansweredMessage(id, 1);
    verify(site, never()).frame(QaSitePlugin.Frame.BUSY, LANG);
  }

  @Test
  void the_daily_limit_is_a_limit_busy_and_a_failed_free_chat_a_retry() {
    when(site.frame(QaSitePlugin.Frame.BUSY, LANG)).thenReturn("limit");
    when(site.frame(QaSitePlugin.Frame.RETRY, LANG)).thenReturn("again");
    when(store.insertFree(any(), any(), eq(settings), eq(NOW))).thenReturn(QaStore.FreeInsert.BUSY);
    var capped = (Prepared.Immediate) pipeline.prepare(command(QaKind.FREE, QUESTION));
    assertThat(capped.outcome())
        .isEqualTo(new QaOutcome.Busy("limit", QaOutcome.Busy.Reason.LIMIT));

    when(store.insertFree(any(), any(), eq(settings), eq(NOW)))
        .thenReturn(QaStore.FreeInsert.INSERTED);
    when(gateway.complete(any())).thenThrow(new AllProvidersExhaustedException());
    when(repo.markFailed(id, "all_providers_exhausted")).thenReturn(true);
    var job = (Prepared.Job) pipeline.prepare(command(QaKind.FREE, QUESTION));
    assertThat(pipeline.generate(job))
        .isEqualTo(new QaOutcome.Busy("again", QaOutcome.Busy.Reason.RETRY));
  }

  /** Manual test 2026-12-13: history rows had no question and refusals looked like answers. */
  @Test
  void the_history_list_carries_a_question_preview_and_marks_refusals() {
    byte[] firstEnc = {7};
    QaReading refused =
        QaReading.create(
            id, subject, QaKind.FREE, TOPIC, LANG, "", QaStatus.REFUSED, "OFF_TOPIC", NOW);
    when(repo.listBySubject(subject.id(), 50))
        .thenReturn(List.of(new QaRepositoryPort.Listed(refused, 0, firstEnc)));
    when(cipher.decrypt(id + ":0", firstEnc))
        .thenReturn("Năm sau tôi định mở một quán cà phê nhỏ ở đầu ngõ nhà mình, liệu có ổn");

    ReadingSummary row = pipeline.list("token").getFirst();

    assertThat(row.refused()).isTrue();
    assertThat(row.questionPreview())
        .startsWith("Năm sau tôi định mở một quán cà phê")
        .endsWith("…")
        .hasSizeLessThanOrEqualTo(60);
  }

  @Test
  void a_listed_row_without_its_first_question_has_no_preview() {
    when(repo.listBySubject(subject.id(), 50))
        .thenReturn(List.of(new QaRepositoryPort.Listed(reading(QaStatus.ANSWERED), 1)));

    ReadingSummary row = pipeline.list("token").getFirst();

    assertThat(row.questionPreview()).isEmpty();
    assertThat(row.refused()).isFalse();
    verify(cipher, never()).decrypt(any(), any());
  }

  /** A follow-up that named another area is listed with the topic it was read under. */
  @Test
  void each_message_of_a_reading_carries_the_topic_it_was_read_under() {
    byte[] q1 = {11};
    byte[] q2 = {12};
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.ANSWERED)));
    when(repo.messages(id))
        .thenReturn(
            List.of(
                new QaRepositoryPort.StoredMessage(
                    id, 2, UUID.randomUUID(), q2, ENC, null, NOW, NOW),
                message(0, id, ENC),
                new QaRepositoryPort.StoredMessage(
                    id, 1, UUID.randomUUID(), q1, ENC, null, NOW, NOW)));
    when(cipher.decrypt(any(), any())).thenReturn("text");
    when(cipher.decrypt(id + ":1", q1)).thenReturn("other area");
    when(cipher.decrypt(id + ":2", q2)).thenReturn("tell me more");
    when(site.supportsTopic("health")).thenReturn(true);
    when(site.answeredTopic(TOPIC, "other area", LANG)).thenReturn("health");
    when(site.answeredTopic("health", "tell me more", LANG)).thenReturn("health");

    var messages = pipeline.get("token", id).messages();

    assertThat(messages).extracting(ReadingDetail.Message::seq).containsExactly(0, 1, 2);
    assertThat(messages)
        .extracting(ReadingDetail.Message::topicKey)
        .containsExactly(TOPIC, "health", "health");
  }

  /** Manual test 2026-12-13: a fresh guest on a used chart was shown 3 free chats. */
  @Test
  void the_free_quota_counts_the_callers_chart_too() {
    when(site.chartHash("token")).thenReturn(Optional.of("chart"));
    when(repo.freeUsedBefore(eq(subject.id()), eq("chart"), any())).thenReturn(false);
    when(repo.countFreeBySubject(eq(subject.id()), any())).thenReturn(0);
    when(repo.countFreeByChart(eq("chart"), any())).thenReturn(3);

    assertThat(pipeline.freeQuota("token")).isEqualTo(new FreeQuota(3, 3, 0));
  }

  @Test
  void without_a_chart_the_free_quota_is_the_subjects_own() {
    when(repo.countFreeBySubject(eq(subject.id()), any())).thenReturn(1);

    assertThat(pipeline.freeQuota("token")).isEqualTo(new FreeQuota(3, 1, 2));
    verify(repo, never()).countFreeByChart(any(), any());
    verify(repo).freeUsedBefore(eq(subject.id()), isNull(), any());
  }

  // ---------------------------------------------------------------- relatives

  private final UUID relative = UUID.randomUUID();
  private final QaSitePlugin.Subject son = new QaSitePlugin.Subject(relative, "con_trai", "Minh");

  @Test
  void needsChoice_notStoredNotCharged() {
    SubjectChoice auto = new SubjectChoice(null, true, false);
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(auto)))
        .thenThrow(new SubjectChoiceException("need_relative", "con_trai", List.of()));
    when(site.frame(QaSitePlugin.Frame.NEED_RELATIVE, LANG)).thenReturn("add your son");

    var result = (Prepared.Immediate) pipeline.prepare(command(QaKind.PAID, QUESTION, auto));

    assertThat(result.outcome())
        .isEqualTo(
            new QaOutcome.NeedsChoice("need_relative", "con_trai", List.of(), "add your son"));
    verify(store, never()).insert(any(), any());
    verify(store, never()).insertFree(any(), any(), any(), any());
    verify(identity, never()).consume(any(), any(), any());
    verify(identity, never()).consume(any(), any(), any(), any());
    verifyNoInteractions(gateway);
  }

  @Test
  void needsChoice_frames_each_kind_and_carries_the_options() {
    SubjectChoice auto = new SubjectChoice(null, true, false);
    var options =
        List.of(
            new QaOutcome.NeedsChoice.Option(UUID.randomUUID(), "Minh"),
            new QaOutcome.NeedsChoice.Option(UUID.randomUUID(), "An"));
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(auto)))
        .thenThrow(new SubjectChoiceException("choose_relative", "con_trai", options));
    when(site.frame(QaSitePlugin.Frame.CHOOSE_RELATIVE, LANG)).thenReturn("which one");

    var chosen = (Prepared.Immediate) pipeline.prepare(command(QaKind.FREE, QUESTION, auto));
    assertThat(chosen.outcome())
        .isEqualTo(new QaOutcome.NeedsChoice("choose_relative", "con_trai", options, "which one"));
    assertThat(chosen.outcome().toString()).doesNotContain("Minh");

    org.mockito.Mockito.doThrow(new SubjectChoiceException("need_family_pass", "con_trai", null))
        .when(site)
        .prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(auto));
    when(site.frame(QaSitePlugin.Frame.NEED_FAMILY_PASS, LANG)).thenReturn("buy the pass");
    var pass = (Prepared.Immediate) pipeline.prepare(command(QaKind.PAID, QUESTION, auto));
    assertThat(((QaOutcome.NeedsChoice) pass.outcome()).text()).isEqualTo("buy the pass");
    assertThat(((QaOutcome.NeedsChoice) pass.outcome()).options()).isEmpty();
    verify(store, never()).insertFree(any(), any(), any(), any());
    verify(store, never()).insert(any(), any());
    assertThatThrownBy(() -> new SubjectChoiceException("bogus", null, List.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void freeWithRelative_conflict() {
    assertThatThrownBy(
            () ->
                pipeline.prepare(
                    command(QaKind.FREE, QUESTION, new SubjectChoice(relative, false, false))))
        .isInstanceOf(QaConflictException.class)
        .hasMessage("Q&A conflict: free_self_only");
    verify(site, never()).prepare(any(), any(), any(), any(), any());

    verify(store, never()).insertFree(any(), any(), any(), any());
    verify(store, never()).insert(any(), any());
  }

  /**
   * Ruling (Task 7): a relative the site detected in a FREE question is offered as a family-pass
   * choice (or ask on the caller's own chart), never a 409; nothing stored or charged.
   */
  @Test
  void a_relative_detected_in_a_free_question_needs_the_family_pass() {
    SubjectChoice auto = new SubjectChoice(null, true, false);
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(auto)))
        .thenReturn(new Context<>("son-chart", 2026, "facts", son));
    when(site.frame(QaSitePlugin.Frame.NEED_FAMILY_PASS, LANG)).thenReturn("buy the pass");

    var result = (Prepared.Immediate) pipeline.prepare(command(QaKind.FREE, QUESTION, auto));

    assertThat(result.outcome())
        .isEqualTo(
            new QaOutcome.NeedsChoice(
                "need_family_pass",
                "con_trai",
                List.of(new QaOutcome.NeedsChoice.Option(relative, "Minh")),
                "buy the pass"));
    verify(store, never()).insertFree(any(), any(), any(), any());
    verify(store, never()).insert(any(), any());
    verify(identity, never()).consume(any(), any(), any(), any());
  }

  @Test
  void a_question_the_site_refuses_once_the_subject_is_known_is_stored_refused_uncharged() {
    SubjectChoice auto = new SubjectChoice(null, true, false);
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(auto)))
        .thenThrow(new SubjectRefusedException(RefusalReason.OTHER_PERSON));
    when(site.refusal(RefusalReason.OTHER_PERSON, TOPIC, LANG)).thenReturn("not their chart");

    var result = (Prepared.Immediate) pipeline.prepare(command(QaKind.PAID, QUESTION, auto));

    assertThat(((QaOutcome.Refused) result.outcome()).reason())
        .isEqualTo(RefusalReason.OTHER_PERSON);
    var stored = ArgumentCaptor.forClass(QaReading.class);
    verify(store).insert(stored.capture(), any());
    assertThat(stored.getValue().status()).isEqualTo(QaStatus.REFUSED);
    assertThat(stored.getValue().relativeId()).isNull();
    verify(identity, never()).consume(any(), any(), any());
    verify(identity, never()).consume(any(), any(), any(), any());
  }

  /** Task 6 review: a refusal for a picked relative is listed under that relative. */
  @Test
  void a_refused_question_for_a_picked_relative_is_stored_with_that_relative() {
    SubjectChoice pick = new SubjectChoice(relative, false, false);
    when(site.scope(QUESTION, LANG)).thenReturn(new Scope("out", RefusalReason.OFF_TOPIC, false));
    when(site.subject("token", relative)).thenReturn(son);

    pipeline.prepare(command(QaKind.PAID, QUESTION, pick));

    var stored = ArgumentCaptor.forClass(QaReading.class);
    verify(store).insert(stored.capture(), any());
    assertThat(stored.getValue().status()).isEqualTo(QaStatus.REFUSED);
    assertThat(stored.getValue().relativeId()).isEqualTo(relative);
    assertThat(stored.getValue().relativeLabel()).isEqualTo("Minh");
    assertThat(stored.getValue().relation()).isEqualTo("con_trai");
    verify(site, never()).prepare(any(), any(), any(), any(), any());

    // the caller's own refusal never looks a relative up
    pipeline.prepare(
        new AskCommand("token", UUID.randomUUID(), QaKind.PAID, TOPIC, QUESTION, LANG));
    verify(site, times(1)).subject(any(), any());
  }

  /** Task 6 review: a renamed relative's answer is not served under the old name. */
  @Test
  void the_relative_cache_key_includes_the_label() {
    SubjectChoice pick = new SubjectChoice(relative, false, false);
    when(identity.consume(eq(subject.id()), any(), eq(TOPIC), eq(relative)))
        .thenReturn(new ConsumeOutcome.Charged("PASS"));
    when(repo.markCharged(any(), eq("PASS"))).thenReturn(true);
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(pick)))
        .thenReturn(new Context<>("son-chart", 2026, "facts", son));
    var minh = (Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION, pick));

    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(pick)))
        .thenReturn(
            new Context<>(
                "son-chart", 2026, "facts", new QaSitePlugin.Subject(relative, "con_trai", "Bin")));
    var bin =
        (Prepared.Job)
            pipeline.prepare(
                new AskCommand(
                    "token", UUID.randomUUID(), QaKind.PAID, TOPIC, QUESTION, LANG, pick));

    assertThat(bin.cacheKey()).isNotEqualTo(minh.cacheKey());
  }

  @Test
  void paidWithRelative_passesRelativeIdToConsume() {
    SubjectChoice pick = new SubjectChoice(relative, false, false);
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(pick)))
        .thenReturn(new Context<>("son-chart", 2026, "facts", son));
    when(identity.consume(subject.id(), id, TOPIC, relative))
        .thenReturn(new ConsumeOutcome.Charged("PASS"));
    when(repo.markCharged(id, "PASS")).thenReturn(true);

    var job = (Prepared.Job) pipeline.prepare(command(QaKind.PAID, QUESTION, pick));

    verify(identity).consume(subject.id(), id, TOPIC, relative);
    verify(identity, never()).consume(any(), any(), any());
    var stored = ArgumentCaptor.forClass(QaReading.class);
    verify(store).insert(stored.capture(), any());
    assertThat(stored.getValue().relativeId()).isEqualTo(relative);
    assertThat(stored.getValue().relativeLabel()).isEqualTo("Minh");
    assertThat(stored.getValue().relation()).isEqualTo("con_trai");
    assertThat(stored.getValue().chartHash()).isEqualTo("son-chart");
    assertThat(stored.getValue().toString()).doesNotContain("Minh");

    // the same chart and question for the caller's own reading caches apart from the relative's
    UUID own = UUID.randomUUID();
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(SubjectChoice.SELF_AUTO_OFF)))
        .thenReturn(new Context<>("son-chart", 2026, "facts"));
    when(identity.consume(subject.id(), own, TOPIC)).thenReturn(new ConsumeOutcome.Charged("PASS"));
    when(repo.markCharged(own, "PASS")).thenReturn(true);
    var self =
        (Prepared.Job)
            pipeline.prepare(
                new AskCommand("token", own, QaKind.PAID, TOPIC, QUESTION, LANG, null));
    assertThat(self.cacheKey()).isNotEqualTo(job.cacheKey());
  }

  @Test
  void a_relative_reading_refused_by_identity_is_discarded_with_its_reason() {
    SubjectChoice pick = new SubjectChoice(relative, false, false);
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(pick)))
        .thenReturn(new Context<>("son-chart", 2026, "facts", son));
    when(identity.consume(subject.id(), id, TOPIC, relative))
        .thenReturn(new ConsumeOutcome.Refused("family_pass_required"));
    when(repo.deleteUncharged(id)).thenReturn(true);

    assertThatThrownBy(() -> pipeline.prepare(command(QaKind.PAID, QUESTION, pick)))
        .isInstanceOf(QaConflictException.class)
        .hasMessage("Q&A conflict: family_pass_required");
    verify(repo).deleteUncharged(id);
  }

  @Test
  void followUpKeepsSubject() {
    UUID followUp = UUID.randomUUID();
    QaReading forSon = reading(QaStatus.ANSWERED).withRelative(relative, "Minh", "con_trai");
    when(repo.find(id)).thenReturn(Optional.of(forSon));
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), any()))
        .thenReturn(new Context<>("son-chart", 2026, "facts", son));
    when(site.prompt(any(), eq(TOPIC), any(), any(), any(), eq(true), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), isNull(), eq(NOW)))
        .thenReturn(new QaStore.FollowUpSlot.Reserved(1, List.of()));

    var job =
        (Prepared.Job)
            pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));

    assertThat(job.seq()).isEqualTo(1);
    verify(site)
        .prepare(
            eq("token"),
            eq(TOPIC),
            any(),
            eq(LANG),
            eq(new SubjectChoice(relative, false, false, true)));
    verify(identity, never()).consume(any(), any(), any(), any());
  }

  @Test
  void a_follow_up_the_site_refuses_once_the_subject_is_known_is_not_reserved() {
    UUID followUp = UUID.randomUUID();
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.ANSWERED)));
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), any()))
        .thenThrow(new SubjectRefusedException(RefusalReason.OTHER_PERSON));
    when(site.refusal(RefusalReason.OTHER_PERSON, TOPIC, LANG)).thenReturn("not their chart");

    var result =
        (Prepared.Immediate)
            pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));

    assertThat(result.outcome()).isInstanceOf(QaOutcome.Refused.class);
    verify(store, never()).reserveFollowUp(any(), any(), any(), any(), any(), any(), any());
  }

  @Test
  void a_follow_up_on_the_callers_own_reading_stays_on_their_chart() {
    UUID followUp = UUID.randomUUID();
    when(repo.find(id)).thenReturn(Optional.of(reading(QaStatus.ANSWERED)));
    when(site.prompt(any(), eq(TOPIC), any(), any(), any(), eq(true), eq(LANG)))
        .thenAnswer(call -> echo(call.getArgument(2), null));
    when(store.reserveFollowUp(
            eq(id), eq(subject.id()), eq(followUp), any(), eq(NOW), isNull(), eq(NOW)))
        .thenReturn(new QaStore.FollowUpSlot.Reserved(1, List.of()));

    pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));

    verify(site).prepare(eq("token"), eq(TOPIC), any(), eq(LANG), eq(SubjectChoice.SELF_AUTO_OFF));
  }

  @Test
  void a_follow_up_whose_subject_needs_a_choice_is_not_reserved() {
    UUID followUp = UUID.randomUUID();
    when(repo.find(id))
        .thenReturn(
            Optional.of(reading(QaStatus.ANSWERED).withRelative(relative, "Minh", "con_trai")));
    when(site.prepare(eq("token"), eq(TOPIC), any(), eq(LANG), any()))
        .thenThrow(new SubjectChoiceException("need_family_pass", "con_trai", List.of()));
    when(site.frame(QaSitePlugin.Frame.NEED_FAMILY_PASS, LANG)).thenReturn("buy the pass");

    var result =
        (Prepared.Immediate)
            pipeline.prepareFollowUp(new FollowUpCommand("token", id, followUp, QUESTION, LANG));

    assertThat(result.outcome()).isInstanceOf(QaOutcome.NeedsChoice.class);
    verify(store, never()).reserveFollowUp(any(), any(), any(), any(), any(), any(), any());
  }

  @Test
  void history_and_detail_carry_the_relative() {
    QaReading forSon = reading(QaStatus.ANSWERED).withRelative(relative, "Minh", "con_trai");
    when(repo.listBySubject(subject.id(), 50))
        .thenReturn(List.of(new QaRepositoryPort.Listed(forSon, 0)));
    ReadingSummary row = pipeline.list("token").getFirst();
    assertThat(row.relativeId()).isEqualTo(relative);
    assertThat(row.relativeLabel()).isEqualTo("Minh");
    assertThat(row.relation()).isEqualTo("con_trai");

    when(repo.find(id)).thenReturn(Optional.of(forSon));
    when(repo.messages(id)).thenReturn(List.of(message(0, id, ENC)));
    when(cipher.decrypt(any(), any())).thenReturn("text");
    ReadingDetail detail = pipeline.get("token", id);
    assertThat(detail.relativeId()).isEqualTo(relative);
    assertThat(detail.relativeLabel()).isEqualTo("Minh");
    assertThat(detail.relation()).isEqualTo("con_trai");
    assertThat(pipeline.get("token", id).toString()).doesNotContain("Minh");

    QaReading own = reading(QaStatus.ANSWERED).withRelative(null, "Minh", "con_trai");
    assertThat(own.relativeLabel()).isNull();
    assertThat(own.relation()).isNull();
  }

  @Test
  void the_default_plugin_and_identity_overloads_keep_the_callers_own_chart() {
    QaSitePlugin<String> plugin = mock(TestSite.class, org.mockito.Mockito.CALLS_REAL_METHODS);
    org.mockito.Mockito.doReturn(new Context<>("chart", 2026, "facts"))
        .when(plugin)
        .prepare("token", TOPIC, QUESTION, LANG);
    var context =
        plugin.prepare("token", TOPIC, QUESTION, LANG, new SubjectChoice(null, true, false));
    assertThat(context.subject()).isEqualTo(QaSitePlugin.Subject.SELF);
    assertThat(context.subject().self()).isTrue();
    assertThat(son.toString()).doesNotContain("Minh");
    assertThat(new Context<>("c", 2026, "f", null).subject()).isEqualTo(QaSitePlugin.Subject.SELF);

    IdentityPort port = mock(IdentityPort.class, org.mockito.Mockito.CALLS_REAL_METHODS);
    org.mockito.Mockito.doReturn(new ConsumeOutcome.Charged("CREDIT"))
        .when(port)
        .consume(subject.id(), id, TOPIC);
    assertThat(port.consume(subject.id(), id, TOPIC, null))
        .isEqualTo(new ConsumeOutcome.Charged("CREDIT"));
    assertThatThrownBy(() -> port.consume(subject.id(), id, TOPIC, relative))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThat(SubjectChoice.of(null)).isSameAs(SubjectChoice.SELF_AUTO_OFF);
    assertThat(SubjectChoice.of(relative).followUp()).isTrue();
    assertThat(new SubjectChoice(relative, false, false).followUp()).isFalse();
    assertThat(plugin.subject("token", relative)).isEqualTo(QaSitePlugin.Subject.SELF);
    assertThat(new AskCommand("t", id, QaKind.FREE, TOPIC, QUESTION, LANG).choice())
        .isEqualTo(SubjectChoice.SELF_AUTO_OFF);
  }

  private AskCommand command(QaKind kind, String question, SubjectChoice choice) {
    return new AskCommand("token", id, kind, TOPIC, question, LANG, choice);
  }

  private QaReading reading(QaStatus status) {
    return QaReading.create(id, subject, QaKind.PAID, TOPIC, LANG, "chart", status, null, NOW);
  }

  private QaRepositoryPort.StoredMessage message(int seq, UUID messageId, byte[] answer) {
    return new QaRepositoryPort.StoredMessage(id, seq, messageId, ENC, answer, null, NOW, NOW);
  }

  private static PromptData echo(String question, Fallback fallback) {
    return new PromptData(
        new Prompt(List.of(new Prompt.Msg("user", question)), 300), List.of(), fallback);
  }

  private interface TestSite extends QaSitePlugin<String> {}
}
