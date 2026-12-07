package dev.platform.reading.core.application.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.platform.reading.core.application.qa.QaRepositoryPort.NewMessage;
import dev.platform.reading.core.application.qa.QaRepositoryPort.StoredMessage;
import dev.platform.reading.core.application.qa.QaStore.FollowUpSlot;
import dev.platform.reading.core.application.qa.QaStore.FreeInsert;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QaStoreTest {

  private static final Instant NOW = Instant.parse("2026-11-28T00:00:00Z");
  private static final String TOPIC = "compatibility";
  private static final byte[] TEXT = {1};

  private final QaRepositoryPort repo = mock(QaRepositoryPort.class);
  private final QaStore store = new QaStore(repo);
  private final UUID id = UUID.randomUUID();
  private final IdentitySubject subject = new IdentitySubject("account", UUID.randomUUID());
  private final NewMessage first = new NewMessage(0, id, TEXT, null);

  @Test
  void free_insert_locks_the_chart_before_checking_quota_and_keeps_the_site_topic() {
    QaReading reading = reading(QaKind.FREE, QaStatus.PENDING);
    QaSettings settings = new QaSettings(2, 10, Duration.ofHours(24));
    when(repo.insert(reading, first)).thenReturn(true, false);

    assertThat(store.insertFree(reading, first, settings, NOW)).isEqualTo(FreeInsert.INSERTED);
    var order = inOrder(repo);
    order.verify(repo).lockChart("chart");
    order.verify(repo).countFreeBySubject(subject.id(), NOW);
    order.verify(repo).insert(reading, first);
    assertThat(reading.topicKey()).isEqualTo(TOPIC);
    assertThat(store.insertFree(reading, first, settings, NOW)).isEqualTo(FreeInsert.DUPLICATE);

    when(repo.countFreeGlobal(NOW)).thenReturn(10);
    assertThat(store.insertFree(reading, first, settings, NOW)).isEqualTo(FreeInsert.BUSY);
    when(repo.countFreeModelByChart("chart", NOW)).thenReturn(settings.freeModelDailyPerSubject());
    assertThat(store.insertFree(reading, first, settings, NOW)).isEqualTo(FreeInsert.MODEL_LIMIT);
    when(repo.countFreeByChart("chart", NOW)).thenReturn(2);
    assertThatThrownBy(() -> store.insertFree(reading, first, settings, NOW))
        .isInstanceOf(QaConflictException.class)
        .hasMessage("Q&A conflict: free_quota");
  }

  @Test
  void reserves_the_lowest_unused_followup_and_replays_an_existing_message() {
    UUID messageId = UUID.randomUUID();
    QaReading reading = reading(QaKind.PAID, QaStatus.ANSWERED);
    when(repo.findForUpdate(id)).thenReturn(Optional.of(reading));
    StoredMessage earlier = message(2, UUID.randomUUID());
    var newMessage = new NewMessage(1, messageId, TEXT, null);
    when(repo.messages(id)).thenReturn(List.of(earlier));
    when(repo.insertMessage(id, newMessage, NOW)).thenReturn(true);

    assertThat(store.reserveFollowUp(id, subject.id(), messageId, seq -> newMessage, NOW))
        .isEqualTo(new FollowUpSlot.Reserved(1, List.of(earlier)));
    StoredMessage replay = message(1, messageId);
    when(repo.messageByClientId(messageId)).thenReturn(Optional.of(replay));
    assertThat(store.reserveFollowUp(id, subject.id(), messageId, seq -> newMessage, NOW))
        .isEqualTo(new FollowUpSlot.Replay(replay));
  }

  @Test
  void a_free_reading_takes_follow_ups_only_with_free_limits_and_within_them() {
    UUID messageId = UUID.randomUUID();
    QaReading reading = reading(QaKind.FREE, QaStatus.ANSWERED);
    QaSettings settings = new QaSettings(2, 10, Duration.ofHours(24));
    when(repo.findForUpdate(id)).thenReturn(Optional.of(reading));
    when(repo.messages(id)).thenReturn(List.of());
    var newMessage = new NewMessage(1, messageId, TEXT, null);
    when(repo.insertMessage(id, newMessage, NOW)).thenReturn(true);

    // without free limits (a site that keeps follow-ups PAID only)
    assertThatThrownBy(
            () -> store.reserveFollowUp(id, subject.id(), messageId, seq -> newMessage, NOW))
        .isInstanceOf(QaConflictException.class)
        .hasMessage("Q&A conflict: reading_not_answered");

    assertThat(
            store.reserveFollowUp(
                id, subject.id(), messageId, seq -> newMessage, NOW, settings, NOW))
        .isEqualTo(new FollowUpSlot.Reserved(1, List.of()));
    var order = inOrder(repo);
    order.verify(repo).lockChart("chart");
    order.verify(repo).countFreeBySubject(subject.id(), NOW);
    order.verify(repo).insertMessage(id, newMessage, NOW);

    when(repo.countFreeGlobal(NOW)).thenReturn(10);
    assertThat(
            store.reserveFollowUp(
                id, subject.id(), messageId, seq -> newMessage, NOW, settings, NOW))
        .isEqualTo(new FollowUpSlot.Busy());
    when(repo.countFreeModelBySubject(subject.id(), NOW))
        .thenReturn(settings.freeModelDailyPerSubject());
    assertThat(
            store.reserveFollowUp(
                id, subject.id(), messageId, seq -> newMessage, NOW, settings, NOW))
        .isEqualTo(new FollowUpSlot.Busy());
    when(repo.countFreeBySubject(subject.id(), NOW)).thenReturn(2);
    assertThatThrownBy(
            () ->
                store.reserveFollowUp(
                    id, subject.id(), messageId, seq -> newMessage, NOW, settings, NOW))
        .isInstanceOf(QaConflictException.class)
        .hasMessage("Q&A conflict: free_quota");
    verify(repo).insertMessage(id, newMessage, NOW);
  }

  @Test
  void first_answer_obeys_the_status_and_retry_claim_before_writing_text() {
    UUID claim = UUID.randomUUID();
    assertThat(store.answer(id, 0, TEXT, "provider", List.of(), NOW)).isFalse();
    assertThat(store.answerClaimed(id, claim, TEXT, "provider", NOW)).isFalse();
    when(repo.markAnswered(id, NOW, AnswerSource.LLM)).thenReturn(true);
    when(repo.markAnsweredClaimed(id, claim, NOW)).thenReturn(true);

    assertThatThrownBy(() -> store.answer(id, 0, TEXT, "provider", List.of(), NOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("first message cannot be answered");
    assertThatThrownBy(() -> store.answerClaimed(id, claim, TEXT, "provider", NOW))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("first message cannot be answered");

    when(repo.answerMessage(id, 0, TEXT, "provider", List.of(), NOW)).thenReturn(true);
    assertThat(store.answer(id, 0, TEXT, "provider", List.of(), NOW)).isTrue();
    assertThat(store.answerClaimed(id, claim, TEXT, "provider", NOW)).isTrue();
  }

  @Test
  void only_settled_history_can_be_deleted() {
    when(repo.anyInProgress(subject.id())).thenReturn(true, false);
    when(repo.deleteSettledBySubject(subject.id())).thenReturn(1);
    assertThatThrownBy(() -> store.deleteAll(subject.id()))
        .isInstanceOf(QaConflictException.class)
        .hasMessage("Q&A conflict: reading_in_progress");
    assertThat(store.deleteAll(subject.id())).isEqualTo(1);
  }

  @Test
  void history_merge_and_expiry_delegate_to_the_repository() {
    UUID guest = UUID.randomUUID();
    when(repo.moveGuestReadings(guest, subject.id())).thenReturn(2);
    assertThat(new QaMergeUseCase(repo).merge(guest, subject.id())).isEqualTo(2);

    Duration retention = Duration.ofDays(90);
    new QaRetentionUseCase(repo, retention).purge(NOW);
    verify(repo).purgeFree(NOW.minus(retention));
    verify(repo).purgeCache(NOW.minus(retention));
  }

  @Test
  void paid_extractive_reading_is_owed_until_its_refund_is_recorded() {
    QaReading reading = reading(QaKind.PAID, QaStatus.PENDING);
    assertThat(reading.owed()).isTrue();

    Instant retryAt = NOW.plusSeconds(20);
    Instant retryUntil = NOW.plusSeconds(60);
    QaReading retry = reading.withCreditSource("bundle").withRetry(1, retryAt, retryUntil, "busy");
    assertThat(retry.status()).isEqualTo(QaStatus.RETRYING);
    assertThat(retry.attempts()).isEqualTo(1);
    assertThat(retry.nextAttemptAt()).isEqualTo(retryAt);
    assertThat(retry.retryUntil()).isEqualTo(retryUntil);
    assertThat(retry.lastError()).isEqualTo("busy");
    assertThat(retry.topicKey()).isEqualTo(TOPIC);

    QaReading refused = retry.withStatus(QaStatus.REFUSED).withRefusal("OFF_TOPIC");
    assertThat(refused.refusalReason()).isEqualTo("OFF_TOPIC");
    assertThat(refused.owed()).isTrue();

    QaReading extractive =
        retry
            .withStatus(QaStatus.ANSWERED)
            .withAnsweredAt(NOW)
            .withAnswerSource(AnswerSource.EXTRACTIVE)
            .withLastError("refund_unrecorded");
    assertThat(extractive.answeredAt()).isEqualTo(NOW);
    assertThat(extractive.lastError()).isEqualTo("refund_unrecorded");
    assertThat(extractive.owed()).isTrue();
    assertThat(extractive.withRefundedAt(NOW).owed()).isFalse();
    assertThat(extractive.withAnswerSource(AnswerSource.LLM).owed()).isFalse();
  }

  private QaReading reading(QaKind kind, QaStatus status) {
    return QaReading.create(id, subject, kind, TOPIC, "en", "chart", status, null, NOW);
  }

  private StoredMessage message(int seq, UUID messageId) {
    return new StoredMessage(id, seq, messageId, TEXT, null, null, NOW, null);
  }
}
