package dev.platform.reading.tuvi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.reading.core.adapter.out.persistence.JdbcQaRepository;
import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.IdentitySubject;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaReading;
import dev.platform.reading.core.application.qa.QaRepositoryPort.NewMessage;
import dev.platform.reading.core.application.qa.QaStatus;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The compare-and-set SQL of every status change, against real Postgres and V4. */
class JdbcQaRepositoryIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final Instant NOW = Instant.parse("2026-11-25T03:00:00Z");
  static JdbcTemplate jdbc;

  final IdentitySubject subject = new IdentitySubject("account", UUID.randomUUID());
  JdbcQaRepository repo;

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
    jdbc = new JdbcTemplate(ds);
  }

  @BeforeEach
  void clean() {
    jdbc.update("delete from qa_reading");
    repo = new JdbcQaRepository(jdbc);
  }

  UUID insert(QaStatus status) {
    UUID id = UUID.randomUUID();
    repo.insert(
        QaReading.create(
            id,
            subject,
            QaKind.PAID,
            QaTopic.TaiLoc.name(),
            "vi",
            "h",
            QaStatus.PENDING,
            null,
            NOW),
        new NewMessage(0, id, new byte[] {1}, new byte[] {2}));
    if (status != QaStatus.PENDING) {
      jdbc.update("update qa_reading set status = ? where id = ?", status.name(), id);
    }
    return id;
  }

  QaStatus status(UUID id) {
    return QaStatus.valueOf(
        jdbc.queryForObject("select status from qa_reading where id = ?", String.class, id));
  }

  @Test
  void every_transition_follows_the_table() {
    for (QaStatus from : QaStatus.values()) {
      for (QaStatus to :
          List.of(
              QaStatus.ANSWERED,
              QaStatus.RETRYING,
              QaStatus.REFUND_PENDING,
              QaStatus.REFUSED,
              QaStatus.FAILED)) {
        UUID id = insert(from);
        boolean changed =
            switch (to) {
              case ANSWERED -> repo.markAnswered(id, NOW, AnswerSource.LLM);
              case RETRYING -> repo.markRetrying(id, 1, NOW, NOW, "x");
              case REFUND_PENDING -> repo.markRefundPending(id, "x");
              case REFUSED -> repo.markRefused(id, RefusalReason.OFF_TOPIC);
              default -> repo.markFailed(id, "x");
            };
        // ANSWERED -> REFUND_PENDING is for extractive answers only (none here: SQL refuses it)
        boolean expected =
            from.canMoveTo(to) && !(from == QaStatus.ANSWERED && to == QaStatus.REFUND_PENDING);
        assertThat(changed).as(from + " -> " + to).isEqualTo(expected);
        assertThat(status(id)).as(from + " -> " + to).isEqualTo(changed ? to : from);
      }
    }
  }

  @Test
  void answered_reading_is_not_overwritten() {
    UUID id = insert(QaStatus.PENDING);
    assertThat(repo.markAnswered(id, NOW, AnswerSource.LLM)).isTrue();

    assertThat(repo.markRetrying(id, 1, NOW, NOW, "internal")).isFalse();
    assertThat(repo.markFailed(id, "internal")).isFalse();
    assertThat(repo.markRefundPending(id, "x")).isFalse();
    assertThat(repo.markAnswered(id, NOW, AnswerSource.LLM)).isFalse();

    assertThat(status(id)).isEqualTo(QaStatus.ANSWERED);
    assertThat(
            jdbc.queryForObject("select last_error from qa_reading where id = ?", String.class, id))
        .isNull();
  }

  String answerSource(UUID id) {
    return jdbc.queryForObject(
        "select answer_source from qa_reading where id = ?", String.class, id);
  }

  @Test
  void answer_source_is_written_with_the_answer_and_read_back() {
    UUID llm = insert(QaStatus.PENDING);
    UUID kb = insert(QaStatus.PENDING);

    assertThat(repo.markAnswered(llm, NOW, AnswerSource.LLM)).isTrue();
    assertThat(repo.markAnswered(kb, NOW, AnswerSource.EXTRACTIVE)).isTrue();

    assertThat(answerSource(llm)).isEqualTo("llm");
    assertThat(answerSource(kb)).isEqualTo("extractive");
    assertThat(repo.find(kb).orElseThrow().answerSource()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(repo.find(insert(QaStatus.PENDING)).orElseThrow().answerSource()).isNull();
    assertThatThrownBy(
            () -> jdbc.update("update qa_reading set answer_source = 'bogus' where id = ?", llm))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
  }

  @Test
  void the_retry_job_answer_is_a_model_answer() {
    UUID id = insert(QaStatus.RETRYING);
    UUID claim = UUID.randomUUID();
    jdbc.update("update qa_reading set claim_token = ? where id = ?", claim, id);

    assertThat(repo.markAnsweredClaimed(id, claim, NOW)).isTrue();

    assertThat(answerSource(id)).isEqualTo("llm");
  }

  @Test
  void an_extractive_answer_is_refunded_like_a_refusal_a_model_answer_never() {
    UUID kb = insert(QaStatus.PENDING);
    repo.markCharged(kb, "CREDIT");
    repo.markAnswered(kb, NOW, AnswerSource.EXTRACTIVE);
    UUID llm = insert(QaStatus.PENDING);
    repo.markCharged(llm, "CREDIT");
    repo.markAnswered(llm, NOW, AnswerSource.LLM);

    // owed until the refund is recorded: never deleted, found by the recovery sweep
    assertThat(repo.anyInProgress(subject.id())).isTrue();
    assertThat(repo.unrefundedRefusals(NOW.plusSeconds(1), 10)).containsExactly(kb);
    assertThat(repo.recordRefund(llm, NOW)).isFalse();
    assertThat(repo.recordNotCharged(llm)).isFalse();
    assertThat(repo.markRefundPending(llm, "x")).isFalse();

    assertThat(repo.recordRefund(kb, NOW)).isTrue();
    assertThat(repo.recordRefund(kb, NOW)).isFalse();
    assertThat(repo.anyInProgress(subject.id())).isFalse();
    assertThat(repo.unrefundedRefusals(NOW.plusSeconds(1), 10)).isEmpty();
    // a recorded refund never goes back to pending
    assertThat(repo.markRefundPending(kb, "x")).isFalse();
    assertThat(status(kb)).isEqualTo(QaStatus.ANSWERED);
  }

  @Test
  void a_failed_extractive_refund_goes_pending_once() {
    UUID kb = insert(QaStatus.PENDING);
    repo.markCharged(kb, "CREDIT");
    repo.markAnswered(kb, NOW, AnswerSource.EXTRACTIVE);

    assertThat(repo.markRefundPending(kb, "refund_unavailable")).isTrue();

    assertThat(status(kb)).isEqualTo(QaStatus.REFUND_PENDING);
    assertThat(repo.markRefundPending(kb, "again")).isFalse();
  }

  @Test
  void kb_and_facts_answers_are_no_free_chat_and_count_for_the_cap_only_after_a_model_call() {
    Instant since = NOW.minusSeconds(60);
    UUID declinedThenKb = null;
    for (AnswerSource source :
        List.of(AnswerSource.LLM, AnswerSource.EXTRACTIVE, AnswerSource.FACTS)) {
      UUID id = UUID.randomUUID();
      repo.insert(
          QaReading.create(
              id,
              subject,
              QaKind.FREE,
              QaTopic.TaiLoc.name(),
              "vi",
              "c",
              QaStatus.PENDING,
              null,
              NOW),
          new NewMessage(0, id, new byte[] {1}, new byte[] {2}));
      if (source != AnswerSource.FACTS) {
        repo.markModelCalled(id); // the llm answer, and a model decline shown as extractive
      }
      repo.markAnswered(id, NOW, source);
      if (source == AnswerSource.EXTRACTIVE) {
        declinedThenKb = id;
      }
    }

    assertThat(answerSource(declinedThenKb)).isEqualTo("extractive");
    assertThat(repo.countFreeBySubject(subject.id(), since)).isEqualTo(1);
    assertThat(repo.countFreeByChart("c", since)).isEqualTo(1);
    assertThat(repo.countFreeGlobal(since)).isEqualTo(2);
    assertThat(repo.countFreeModelBySubject(subject.id(), since)).isEqualTo(2);
    assertThat(repo.countFreeModelByChart("c", since)).isEqualTo(2);
    assertThat(repo.countFreeModelByChart("other", since)).isZero();
  }

  /** Owner 2026-12-11: first-day free chats, and a history delete that gives nothing back. */
  @Test
  void free_use_survives_a_history_delete_and_marks_the_first_day() {
    UUID id = UUID.randomUUID();
    String chart = "first-day-" + id;
    repo.insert(
        QaReading.create(
            id,
            subject,
            QaKind.FREE,
            QaTopic.TaiLoc.name(),
            "vi",
            chart,
            QaStatus.PENDING,
            null,
            NOW),
        new NewMessage(0, id, new byte[] {1}, new byte[] {2}));
    repo.markModelCalled(id);
    repo.markAnswered(id, NOW, AnswerSource.LLM);
    repo.markFreeUsed(subject.id(), chart, NOW);
    repo.markFreeUsed(subject.id(), chart, NOW.plusSeconds(60)); // the first time is kept
    Instant since = NOW.minusSeconds(60);
    int before = repo.countFreeBySubject(subject.id(), since);

    repo.deleteSettledBySubject(subject.id());

    assertThat(repo.countFreeBySubject(subject.id(), since)).isEqualTo(before);
    assertThat(repo.countFreeByChart(chart, since)).isEqualTo(1);
    assertThat(repo.freeUsedBefore(subject.id(), null, NOW)).isFalse();
    assertThat(repo.freeUsedBefore(UUID.randomUUID(), chart, NOW.plusSeconds(1))).isTrue();
    assertThat(repo.freeUsedBefore(subject.id(), null, NOW.plusSeconds(1))).isTrue();
    assertThat(repo.purgeFree(NOW.plusSeconds(1))).isGreaterThanOrEqualTo(0);
    assertThat(repo.countFreeByChart(chart, since)).isZero();
  }

  @Test
  void free_follow_ups_count_as_free_chats_and_their_model_calls_toward_the_caps() {
    jdbc.update("delete from qa_free_call");
    Instant since = NOW.minusSeconds(60);
    UUID free = UUID.randomUUID();
    repo.insert(
        QaReading.create(
            free,
            subject,
            QaKind.FREE,
            QaTopic.TaiLoc.name(),
            "vi",
            "c",
            QaStatus.PENDING,
            null,
            NOW.minusSeconds(86_400)), // yesterday's chat, continued today
        new NewMessage(0, free, new byte[] {1}, new byte[] {2}));
    repo.markModelCalled(free);
    repo.markAnswered(free, NOW.minusSeconds(86_400), AnswerSource.LLM);
    UUID paid = insert(QaStatus.ANSWERED);
    // an answered and a pending follow-up on the free chat, one on the paid reading
    repo.insertMessage(free, new NewMessage(1, UUID.randomUUID(), new byte[] {1}, null), NOW);
    repo.answerMessage(free, 1, new byte[] {3}, "p", List.of(), NOW);
    repo.insertMessage(free, new NewMessage(2, UUID.randomUUID(), new byte[] {1}, null), NOW);
    repo.insertMessage(paid, new NewMessage(1, UUID.randomUUID(), new byte[] {1}, null), NOW);
    // the answered one called a model; so did a declined one whose message is gone
    repo.recordFreeFollowUpCall(free, NOW);
    repo.recordFreeFollowUpCall(free, NOW);
    repo.recordFreeFollowUpCall(paid, NOW); // never recorded for a paid reading

    assertThat(repo.countFreeBySubject(subject.id(), since)).isEqualTo(2);
    assertThat(repo.countFreeByChart("c", since)).isEqualTo(2);
    assertThat(repo.countFreeByChart("h", since)).isZero();
    // two calls plus the pending follow-up
    assertThat(repo.countFreeModelBySubject(subject.id(), since)).isEqualTo(3);
    assertThat(repo.countFreeModelByChart("c", since)).isEqualTo(3);
    assertThat(repo.countFreeGlobal(since)).isEqualTo(3);
    assertThat(repo.countFreeGlobal(NOW.plusSeconds(1))).isZero();

    UUID account = UUID.randomUUID();
    jdbc.update("update qa_reading set subject_kind = 'guest' where id = ?", free);
    repo.moveGuestReadings(subject.id(), account);
    assertThat(repo.countFreeBySubject(account, since)).isEqualTo(2);
    assertThat(repo.countFreeModelBySubject(account, since)).isEqualTo(3);

    assertThat(repo.purgeFree(NOW.plusSeconds(1))).isEqualTo(1);
    assertThat(jdbc.queryForObject("select count(*) from qa_free_call", Integer.class)).isZero();
  }

  @Test
  void the_relative_is_stored_with_the_reading_and_read_back() {
    UUID relative = UUID.randomUUID();
    UUID id = UUID.randomUUID();
    repo.insert(
        QaReading.create(
                id,
                subject,
                QaKind.PAID,
                QaTopic.TaiLoc.name(),
                "vi",
                "son",
                QaStatus.PENDING,
                null,
                NOW)
            .withRelative(relative, "Minh", "con_trai"),
        new NewMessage(0, id, new byte[] {1}, new byte[] {2}));
    UUID own = insert(QaStatus.PENDING);

    QaReading found = repo.find(id).orElseThrow();
    assertThat(found.relativeId()).isEqualTo(relative);
    assertThat(found.relativeLabel()).isEqualTo("Minh");
    assertThat(found.relation()).isEqualTo("con_trai");
    assertThat(repo.findForUpdate(own).orElseThrow().relativeId()).isNull();
    assertThat(repo.listBySubject(subject.id(), 10))
        .extracting(l -> l.reading().relativeLabel())
        .containsExactlyInAnyOrder("Minh", null);
  }

  /** A relative's reading never uses (or, deleted, keeps using) the caller's free chats. */
  @Test
  void freeCountIgnoresRelativeReadings() {
    Instant since = NOW.minusSeconds(60);
    UUID id = UUID.randomUUID();
    String chart = "relative-" + id;
    repo.insert(
        QaReading.create(
                id,
                subject,
                QaKind.FREE,
                QaTopic.TaiLoc.name(),
                "vi",
                chart,
                QaStatus.PENDING,
                null,
                NOW)
            .withRelative(UUID.randomUUID(), "Minh", "con_trai"),
        new NewMessage(0, id, new byte[] {1}, new byte[] {2}));
    assertThat(repo.countFreeBySubject(subject.id(), since)).isZero();
    repo.markModelCalled(id);
    repo.markAnswered(id, NOW, AnswerSource.LLM);
    repo.insertMessage(id, new NewMessage(1, UUID.randomUUID(), new byte[] {1}, null), NOW);

    assertThat(repo.countFreeBySubject(subject.id(), since)).isZero();
    assertThat(repo.countFreeByChart(chart, since)).isZero();

    repo.deleteSettledBySubject(subject.id());
    assertThat(repo.countFreeBySubject(subject.id(), since)).isZero();
    assertThat(repo.countFreeByChart(chart, since)).isZero();
  }

  @Test
  void a_failed_facts_refund_goes_pending_like_an_extractive_one() {
    UUID facts = insert(QaStatus.PENDING);
    repo.markCharged(facts, "CREDIT");
    repo.markAnswered(facts, NOW, AnswerSource.FACTS);

    assertThat(repo.unrefundedRefusals(NOW.plusSeconds(1), 10)).containsExactly(facts);
    assertThat(repo.markRefundPending(facts, "refund_unavailable")).isTrue();
    assertThat(status(facts)).isEqualTo(QaStatus.REFUND_PENDING);
    assertThat(repo.find(facts).orElseThrow().answerSource()).isEqualTo(AnswerSource.FACTS);
  }

  @Test
  void charge_only_on_pending_and_missing_rows_report_false() {
    UUID pending = insert(QaStatus.PENDING);
    UUID refused = insert(QaStatus.REFUSED);

    assertThat(repo.markCharged(pending, "CREDIT")).isTrue();
    assertThat(repo.markCharged(refused, "CREDIT")).isFalse();
    assertThat(repo.markCharged(UUID.randomUUID(), "CREDIT")).isFalse();
    assertThat(repo.markRetrying(UUID.randomUUID(), 1, NOW, NOW, "x")).isFalse();
    // a charged reading is never deleted as "uncharged"
    assertThat(repo.deleteUncharged(pending)).isFalse();
    assertThat(repo.find(pending)).isPresent();
  }

  @Test
  void refund_is_recorded_once_on_a_refused_reading() {
    UUID id = insert(QaStatus.REFUSED);

    assertThat(repo.recordRefund(id, NOW)).isTrue();
    assertThat(repo.recordRefund(id, NOW.plusSeconds(1))).isFalse();
    assertThat(repo.recordRefund(insert(QaStatus.ANSWERED), NOW)).isFalse();
  }

  @Test
  void history_delete_keeps_readings_still_owed_an_answer_or_refund() {
    UUID pending = insert(QaStatus.PENDING);
    UUID retrying = insert(QaStatus.RETRYING);
    UUID refundPending = insert(QaStatus.REFUND_PENDING);
    UUID answered = insert(QaStatus.ANSWERED);
    UUID refused = insert(QaStatus.REFUSED);
    repo.markCharged(pending, "CREDIT");

    assertThat(repo.anyInProgress(subject.id())).isTrue();
    assertThat(repo.deleteSettledBySubject(subject.id())).isEqualTo(2);

    assertThat(repo.find(pending)).isPresent();
    assertThat(repo.find(retrying)).isPresent();
    assertThat(repo.find(refundPending)).isPresent();
    assertThat(repo.find(answered)).isEmpty();
    assertThat(repo.find(refused)).isEmpty();
  }

  UUID insertFree(String chartHash, QaStatus status) {
    UUID id = UUID.randomUUID();
    repo.insert(
        QaReading.create(
            id, subject, QaKind.FREE, QaTopic.TaiLoc.name(), "vi", chartHash, status, null, NOW),
        new NewMessage(0, id, new byte[] {1}, null));
    return id;
  }

  @Test
  void history_delete_tombstones_paid_ids_only_and_atomically() {
    UUID answered = insert(QaStatus.ANSWERED);
    UUID retrying = insert(QaStatus.RETRYING);
    UUID free = insertFree("h", QaStatus.ANSWERED);

    assertThat(repo.deleteSettledBySubject(subject.id())).isEqualTo(2);

    assertThat(repo.deletedPaid(answered)).isTrue();
    assertThat(repo.deletedPaid(retrying)).isFalse(); // owed: kept, not deleted
    assertThat(repo.deletedPaid(free)).isFalse();
    assertThat(repo.deletedPaid(UUID.randomUUID())).isFalse();
    // only the id, the subject and the time are kept
    assertThat(
            jdbc.queryForList(
                "select column_name from information_schema.columns"
                    + " where table_name = 'qa_deleted_reading' order by ordinal_position",
                String.class))
        .containsExactly("id", "subject_id", "deleted_at");
    assertThat(
            jdbc.queryForObject(
                "select subject_id from qa_deleted_reading where id = ?", UUID.class, answered))
        .isEqualTo(subject.id());
  }

  @Test
  void no_refusal_uses_a_free_chat_but_model_calls_count_toward_the_global_cap() {
    Instant since = NOW.minusSeconds(60);
    repo.markModelCalled(insertFree("c", QaStatus.ANSWERED));
    insertFree("c", QaStatus.PENDING);
    repo.markModelCalled(insertFree("c", QaStatus.REFUSED)); // declined by the model
    insertFree("", QaStatus.REFUSED); // guard or scope refusal: never reached the model
    insertFree("c", QaStatus.FAILED); // no provider answered: nothing spent
    repo.markModelCalled(insertFree("c", QaStatus.FAILED)); // every reply filtered out

    assertThat(repo.countFreeBySubject(subject.id(), since)).isEqualTo(2);
    assertThat(repo.countFreeByChart("c", since)).isEqualTo(2);
    assertThat(repo.countFreeGlobal(since)).isEqualTo(4);
    assertThat(repo.countFreeModelBySubject(subject.id(), since)).isEqualTo(4);
    assertThat(repo.countFreeBySubject(subject.id(), NOW.plusSeconds(1))).isZero();
    assertThat(repo.countFreeGlobal(NOW.plusSeconds(1))).isZero();
  }

  @Test
  void delete_during_pending_refund_of_paid_refusal_keeps_row_then_refund_pending() {
    UUID id = insert(QaStatus.PENDING);
    assertThat(repo.markCharged(id, "CREDIT")).isTrue();
    assertThat(repo.markRefused(id, RefusalReason.OFF_TOPIC)).isTrue();

    // the refund HTTP call is in flight: the reading is still owed its refund
    assertThat(repo.anyInProgress(subject.id())).isTrue();
    assertThat(repo.deleteSettledBySubject(subject.id())).isZero();
    assertThat(repo.find(id)).isPresent();

    // the refund failed: compensation is still possible
    assertThat(repo.markRefundPending(id, "refund_unavailable")).isTrue();
    assertThat(status(id)).isEqualTo(QaStatus.REFUND_PENDING);
    assertThat(repo.deleteSettledBySubject(subject.id())).isZero();
  }

  @Test
  void refunded_or_uncharged_refusals_are_settled() {
    UUID refunded = insert(QaStatus.PENDING);
    repo.markCharged(refunded, "CREDIT");
    repo.markRefused(refunded, RefusalReason.OFF_TOPIC);
    assertThat(repo.recordRefund(refunded, NOW)).isTrue();
    UUID guardRefused = insert(QaStatus.REFUSED); // never charged

    // a recorded refund is never moved back to pending
    assertThat(repo.markRefundPending(refunded, "x")).isFalse();
    assertThat(status(refunded)).isEqualTo(QaStatus.REFUSED);
    assertThat(repo.anyInProgress(subject.id())).isFalse();
    assertThat(repo.deleteSettledBySubject(subject.id())).isEqualTo(2);
    assertThat(repo.find(guardRefused)).isEmpty();
  }

  @Test
  void not_charged_refusal_is_settled_without_claiming_a_refund() {
    UUID id = insert(QaStatus.PENDING);
    repo.markCharged(id, "CREDIT");
    repo.markRefused(id, RefusalReason.OFF_TOPIC);
    assertThat(repo.anyInProgress(subject.id())).isTrue();

    assertThat(repo.recordNotCharged(id)).isTrue();

    QaReading r = repo.find(id).orElseThrow();
    assertThat(r.creditSource()).isNull();
    assertThat(r.refundedAt()).isNull();
    assertThat(r.lastError()).isEqualTo("refund:not_charged");
    assertThat(repo.anyInProgress(subject.id())).isFalse();
    assertThat(repo.recordNotCharged(insert(QaStatus.ANSWERED))).isFalse();
    assertThat(repo.deleteSettledBySubject(subject.id())).isEqualTo(2);
  }

  @Test
  void a_message_is_answered_once_and_an_answered_follow_up_is_never_deleted() {
    UUID id = insert(QaStatus.ANSWERED);
    repo.insertMessage(id, new NewMessage(1, UUID.randomUUID(), new byte[] {3}, null), NOW);

    assertThat(repo.answerMessage(id, 1, new byte[] {4}, "fake", List.of("k"), NOW)).isTrue();
    assertThat(repo.answerMessage(id, 1, new byte[] {5}, "fake", List.of(), NOW)).isFalse();
    assertThat(repo.deleteUnansweredMessage(id, 1)).isFalse();
    assertThat(repo.deleteUnansweredMessage(id, 0)).isFalse();
    assertThat(repo.messages(id)).hasSize(2);
    assertThat(repo.messages(id).get(1).answerEnc()).containsExactly(4);
  }

  // ---- jobs (Task 6) ----

  UUID insertAt(QaKind kind, QaStatus status, Instant created) {
    UUID id = UUID.randomUUID();
    repo.insert(
        QaReading.create(
            id, subject, kind, QaTopic.TaiLoc.name(), "vi", "h", QaStatus.PENDING, null, created),
        new NewMessage(0, id, new byte[] {1}, new byte[] {2}));
    jdbc.update("update qa_reading set status = ? where id = ?", status.name(), id);
    return id;
  }

  byte[] prompt(UUID id) {
    return jdbc.queryForObject(
        "select prompt_enc from qa_message where reading_id = ? and seq = 0", byte[].class, id);
  }

  UUID claimToken(UUID id) {
    return jdbc.queryForObject("select claim_token from qa_reading where id = ?", UUID.class, id);
  }

  @Test
  void claim_next_due_leases_one_row_at_a_time() {
    UUID due = insert(QaStatus.PENDING);
    repo.markRetrying(due, 1, NOW, NOW.plusSeconds(86_400), "x");
    UUID later = insert(QaStatus.PENDING);
    repo.markRetrying(later, 1, NOW.plusSeconds(60), NOW.plusSeconds(86_400), "x");
    Instant lease = NOW.plusSeconds(600);
    UUID token = UUID.randomUUID();

    Optional<QaReading> first = repo.claimNextDue(NOW, lease, token);
    Optional<QaReading> second = repo.claimNextDue(NOW, lease, UUID.randomUUID());

    assertThat(first).map(QaReading::id).contains(due);
    assertThat(first.orElseThrow().nextAttemptAt()).isEqualTo(lease);
    assertThat(first.orElseThrow().attempts()).isEqualTo(1);
    assertThat(claimToken(due)).isEqualTo(token);
    assertThat(second).isEmpty();
    // after the lease: the earliest due first, then the other
    assertThat(repo.claimNextDue(lease, lease.plusSeconds(600), UUID.randomUUID()))
        .map(QaReading::id)
        .contains(later);
    assertThat(repo.claimNextDue(lease, lease.plusSeconds(600), UUID.randomUUID()))
        .map(QaReading::id)
        .contains(due);
  }

  @Test
  void claimed_writes_apply_only_for_the_current_claim() {
    UUID id = insert(QaStatus.PENDING);
    repo.markRetrying(id, 1, NOW, NOW.plusSeconds(86_400), "x");
    UUID stale = UUID.randomUUID();
    repo.claimNextDue(NOW, NOW.plusSeconds(600), stale);
    UUID current = UUID.randomUUID();
    repo.claimNextDue(NOW.plusSeconds(601), NOW.plusSeconds(1200), current);

    assertThat(repo.markAnsweredClaimed(id, stale, NOW)).isFalse();
    assertThat(repo.markRetryingClaimed(id, stale, 2, NOW, NOW, "x")).isFalse();
    assertThat(repo.markRefundPendingClaimed(id, stale, "x")).isFalse();
    assertThat(status(id)).isEqualTo(QaStatus.RETRYING);

    assertThat(repo.markRetryingClaimed(id, current, 2, NOW, NOW.plusSeconds(86_400), "x"))
        .isTrue();
    // every status change ends the claim: the same token cannot write twice
    assertThat(claimToken(id)).isNull();
    assertThat(repo.markAnsweredClaimed(id, current, NOW)).isFalse();

    UUID refund = UUID.randomUUID();
    repo.markRefundPending(id, "x");
    repo.claimNextRefund(NOW, NOW.plusSeconds(60), refund);
    assertThat(repo.markRefunded(id, stale, NOW)).isFalse();
    assertThat(repo.markFailedClaimed(id, stale, "x")).isFalse();
    assertThat(repo.markRefunded(id, refund, NOW)).isTrue();
    assertThat(status(id)).isEqualTo(QaStatus.REFUNDED);
  }

  @Test
  void claim_next_refund_honours_the_lease_and_a_grace_period() {
    UUID a = insert(QaStatus.PENDING);
    assertThat(repo.markRefundPending(a, "refund_unavailable")).isTrue();
    UUID deferred = insert(QaStatus.PENDING);
    assertThat(repo.markRefundPending(deferred, "consume_unavailable", NOW.plusSeconds(120)))
        .isTrue();
    insert(QaStatus.RETRYING);

    assertThat(repo.claimNextRefund(NOW, NOW.plusSeconds(60), UUID.randomUUID()))
        .map(QaReading::id)
        .contains(a);
    assertThat(repo.claimNextRefund(NOW.plusSeconds(30), NOW.plusSeconds(90), UUID.randomUUID()))
        .isEmpty();
    assertThat(repo.claimNextRefund(NOW.plusSeconds(120), NOW.plusSeconds(180), UUID.randomUUID()))
        .isPresent();
    assertThat(repo.claimNextRefund(NOW.plusSeconds(120), NOW.plusSeconds(180), UUID.randomUUID()))
        .isPresent();
  }

  @Test
  void mark_refund_pending_clears_a_retry_lease_and_the_prompt() {
    UUID id = insert(QaStatus.PENDING);
    repo.markRetrying(id, 3, NOW.plusSeconds(600), NOW, "x");

    assertThat(repo.markRefundPending(id, "retry_window_elapsed")).isTrue();

    assertThat(repo.find(id).orElseThrow().nextAttemptAt()).isNull();
    assertThat(prompt(id)).isNull();
    assertThat(repo.claimNextRefund(NOW, NOW.plusSeconds(60), UUID.randomUUID())).isPresent();
  }

  @Test
  void refunded_and_failed_drop_the_prompt() {
    UUID refunded = insert(QaStatus.REFUND_PENDING);
    UUID failed = insert(QaStatus.REFUND_PENDING);
    UUID claim = UUID.randomUUID();
    jdbc.update("update qa_reading set claim_token = ? where id = ?", claim, refunded);

    assertThat(repo.markRefunded(refunded, claim, NOW)).isTrue();
    assertThat(repo.markRefunded(refunded, claim, NOW)).isFalse();
    assertThat(repo.markFailed(failed, "refund:not_charged")).isTrue();

    QaReading r = repo.find(refunded).orElseThrow();
    assertThat(r.status()).isEqualTo(QaStatus.REFUNDED);
    assertThat(r.refundedAt()).isEqualTo(NOW);
    assertThat(prompt(refunded)).isNull();
    assertThat(prompt(failed)).isNull();
    assertThat(repo.markRefunded(insert(QaStatus.RETRYING), null, NOW)).isFalse();
  }

  @Test
  void requeue_only_charged_stale_pending() {
    Instant old = NOW.minusSeconds(660);
    UUID charged = insertAt(QaKind.PAID, QaStatus.PENDING, old);
    repo.markCharged(charged, "CREDIT");
    UUID uncharged = insertAt(QaKind.PAID, QaStatus.PENDING, old);
    UUID fresh = insertAt(QaKind.PAID, QaStatus.PENDING, NOW);
    repo.markCharged(fresh, "CREDIT");

    int n = repo.requeueStalePending(NOW.minusSeconds(600), NOW, java.time.Duration.ofHours(24));

    assertThat(n).isEqualTo(1);
    QaReading r = repo.find(charged).orElseThrow();
    assertThat(r.status()).isEqualTo(QaStatus.RETRYING);
    assertThat(r.nextAttemptAt()).isEqualTo(NOW);
    assertThat(r.retryUntil()).isEqualTo(old.plusSeconds(86_400));
    assertThat(r.attempts()).isEqualTo(1);
    assertThat(r.lastError()).isEqualTo("stale_pending");
    assertThat(status(uncharged)).isEqualTo(QaStatus.PENDING);
    assertThat(status(fresh)).isEqualTo(QaStatus.PENDING);
    assertThat(repo.staleUncharged(NOW.minusSeconds(600), 10))
        .extracting(QaReading::id)
        .containsExactly(uncharged);
  }

  @Test
  void unrefunded_refusals_finds_only_owed_old_refusals() {
    Instant old = NOW.minusSeconds(660);
    UUID owed = insertAt(QaKind.PAID, QaStatus.PENDING, old);
    repo.markCharged(owed, "CREDIT");
    repo.markRefused(owed, RefusalReason.OFF_TOPIC);
    UUID refunded = insertAt(QaKind.PAID, QaStatus.PENDING, old);
    repo.markCharged(refunded, "CREDIT");
    repo.markRefused(refunded, RefusalReason.OFF_TOPIC);
    repo.recordRefund(refunded, NOW);
    insertAt(QaKind.PAID, QaStatus.REFUSED, old); // guard refusal, never charged
    UUID fresh = insert(QaStatus.PENDING);
    repo.markCharged(fresh, "CREDIT");
    repo.markRefused(fresh, RefusalReason.OFF_TOPIC);

    assertThat(repo.unrefundedRefusals(NOW.minusSeconds(600), 10)).containsExactly(owed);
  }

  @Test
  void purge_free_keeps_paid_recent_and_owed() {
    jdbc.update("delete from qa_answer_cache");
    Instant old = NOW.minusSeconds(91L * 86_400);
    UUID oldFree = insertAt(QaKind.FREE, QaStatus.ANSWERED, old);
    UUID oldPending = insertAt(QaKind.FREE, QaStatus.PENDING, old);
    UUID recentFree = insertAt(QaKind.FREE, QaStatus.ANSWERED, NOW.minusSeconds(89L * 86_400));
    UUID oldPaid = insertAt(QaKind.PAID, QaStatus.ANSWERED, NOW.minusSeconds(400L * 86_400));
    jdbc.update(
        "insert into qa_answer_cache (cache_key, answer_enc, created_at) values"
            + " ('old', ?, ?), ('new', ?, ?)",
        new byte[] {1},
        java.sql.Timestamp.from(old),
        new byte[] {1},
        java.sql.Timestamp.from(NOW));

    Instant before = NOW.minusSeconds(90L * 86_400);
    assertThat(repo.purgeFree(before)).isEqualTo(1);
    assertThat(repo.purgeCache(before)).isEqualTo(1);

    assertThat(repo.find(oldFree)).isEmpty();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from qa_message where reading_id = ?", Integer.class, oldFree))
        .isZero();
    assertThat(repo.find(oldPending)).isPresent();
    assertThat(repo.find(recentFree)).isPresent();
    assertThat(repo.find(oldPaid)).isPresent();
    assertThat(jdbc.queryForList("select cache_key from qa_answer_cache", String.class))
        .containsExactly("new");
  }

  @Test
  void insert_records_the_prompt_version_only_when_the_repository_has_one() {
    UUID without = insert(QaStatus.PENDING);
    repo = new JdbcQaRepository(jdbc, 10);
    UUID with = insert(QaStatus.PENDING);

    String sql = "select prompt_version from qa_reading where id = ?";
    assertThat(jdbc.queryForObject(sql, Integer.class, without)).isNull();
    assertThat(jdbc.queryForObject(sql, Integer.class, with)).isEqualTo(10);
  }

  @Test
  void deleting_a_reading_deletes_its_review() {
    UUID id = insert(QaStatus.ANSWERED);
    jdbc.update("insert into qa_review (reading_id, rating) values (?, 'good')", id);

    jdbc.update("delete from qa_reading where id = ?", id);

    assertThat(jdbc.queryForObject("select count(*) from qa_review", Integer.class)).isZero();
  }
}
