package dev.platform.reading.tuvi.application.qa;

import static dev.platform.reading.tuvi.application.qa.QaFakes.GOOD;
import static dev.platform.reading.tuvi.application.qa.QaFakes.UNSAFE;
import static dev.platform.reading.tuvi.application.qa.QaFakes.followGood;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.llm.application.LlmGateway;
import dev.platform.llm.domain.LlmMessage;
import dev.platform.llm.domain.LlmTier;
import dev.platform.llm.domain.PaidPricing;
import dev.platform.reading.core.application.qa.AccountRequiredException;
import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.ConsumeOutcome;
import dev.platform.reading.core.application.qa.FreeQuota;
import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaMetricsPort;
import dev.platform.reading.core.application.qa.QaNotFoundException;
import dev.platform.reading.core.application.qa.QaReading;
import dev.platform.reading.core.application.qa.QaSettings;
import dev.platform.reading.core.application.qa.QaStatus;
import dev.platform.reading.core.application.qa.QaStore;
import dev.platform.reading.core.application.qa.RefundOutcome;
import dev.platform.reading.core.application.qa.UnauthenticatedException;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.tuvi.application.UpstreamUnavailableException;
import dev.platform.reading.tuvi.application.qa.QaFakes.FakeCharts;
import dev.platform.reading.tuvi.application.qa.QaFakes.FakeCipher;
import dev.platform.reading.tuvi.application.qa.QaFakes.FakeIdentity;
import dev.platform.reading.tuvi.application.qa.QaFakes.FakeKnowledge;
import dev.platform.reading.tuvi.application.qa.QaFakes.MemoryCache;
import dev.platform.reading.tuvi.application.qa.QaFakes.MemoryRepository;
import dev.platform.reading.tuvi.application.qa.QaFakes.MemoryUsage;
import dev.platform.reading.tuvi.application.qa.QaFakes.MutableClock;
import dev.platform.reading.tuvi.application.qa.QaFakes.ScriptedProvider;
import dev.platform.reading.tuvi.application.qa.QaOutcome.Answered;
import dev.platform.reading.tuvi.application.qa.QaOutcome.Busy;
import dev.platform.reading.tuvi.application.qa.QaOutcome.Queued;
import dev.platform.reading.tuvi.application.qa.QaOutcome.Refused;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@org.junit.jupiter.api.extension.ExtendWith(
    org.springframework.boot.test.system.OutputCaptureExtension.class)
class QaServiceTest {

  static final String Q = "Năm nay chuyện tình duyên của tôi thế nào";
  static final Instant T0 = Instant.parse("2026-11-25T03:00:00Z"); // 10:00 in Vietnam

  final MutableClock clock = new MutableClock(T0);
  final FakeIdentity identity = new FakeIdentity();
  final FakeCharts charts = new FakeCharts();
  final FakeKnowledge knowledge = new FakeKnowledge();
  final ScriptedProvider provider = new ScriptedProvider();
  final MemoryRepository repo = new MemoryRepository();
  final MemoryCache cache = new MemoryCache();
  final FakeCipher cipher = new FakeCipher();
  QaService qa;

  @BeforeEach
  void setUp() {
    identity.add("acc", "account");
    identity.add("guest", "guest");
    identity.add("guest2", "guest");
    LlmGateway gateway =
        new LlmGateway(
            List.of(provider),
            new MemoryUsage(),
            new PaidPricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN),
            clock);
    qa =
        new QaService(
            identity,
            charts,
            knowledge,
            gateway,
            repo,
            new QaStore(repo),
            cache,
            cipher,
            new QaFrames(knowledge),
            clock,
            new QaSettings(3, 500, Duration.ofHours(24)),
            metrics);
  }

  /** Counter calls, as label values. */
  static final class RecordingMetrics implements QaMetricsPort {
    final List<AnswerSource> answers = new ArrayList<>();
    final List<String> intents = new ArrayList<>();
    final List<String> scopes = new ArrayList<>();
    final List<String> noMaterial = new ArrayList<>();

    @Override
    public void scope(String scope) {
      scopes.add(scope);
    }

    @Override
    public void noMaterial(String topic) {
      noMaterial.add(topic);
    }

    @Override
    public void answered(AnswerSource source) {
      answers.add(source);
    }

    @Override
    public void intent(String intentId) {
      intents.add(intentId);
    }
  }

  final RecordingMetrics metrics = new RecordingMetrics();

  /** Set by tests of the paths taken when the knowledge-base answer did not pass the filter. */
  boolean noExtractive;

  QaOutcome run(Prepared p) {
    return switch (p) {
      case Prepared.Immediate i -> i.outcome();
      case Prepared.Job j -> qa.generate(noExtractive ? QaFakes.withoutExtractive(j) : j);
    };
  }

  QaOutcome ask(String bearer, UUID id, QaKind kind, String question) {
    return run(qa.prepare(new AskCommand(bearer, id, kind, QaTopic.TinhDuyen, question, "vi")));
  }

  QaOutcome paid(UUID id) {
    return ask("acc", id, QaKind.PAID, Q);
  }

  QaOutcome followUp(UUID id, String question) {
    return run(qa.prepareFollowUp(new FollowUpCommand("acc", id, UUID.randomUUID(), question)));
  }

  static String reason(Throwable t) {
    return ((QaConflictException) t).reason();
  }

  // ---- PAID ----

  @Test
  void paid_happy_path_charges_then_answers() {
    UUID id = UUID.randomUUID();

    QaOutcome out = paid(id);

    assertThat(out).isInstanceOf(Answered.class);
    Answered a = (Answered) out;
    assertThat(a.text()).isEqualTo(GOOD);
    assertThat(a.followUpsLeft()).isEqualTo(2);
    assertThat(a.seq()).isZero();
    assertThat(a.disclaimer()).isEqualTo("LỜI-NHẮC");
    assertThat(identity.consumed).containsExactly(id + ":TinhDuyen");
    QaReading r = repo.reading(id);
    assertThat(r.status()).isEqualTo(QaStatus.ANSWERED);
    assertThat(r.creditSource()).isEqualTo("CREDIT");
    assertThat(r.answeredAt()).isEqualTo(T0);
    assertThat(provider.requests.get(0).tier()).isEqualTo(LlmTier.ANY);
    assertThat(provider.requests.get(0).temperature()).isEqualTo(0.6);
    // stored encrypted under the message AAD, never as plain text
    var msg = repo.messages(id).get(0);
    assertThat(cipher.decrypt(id + ":0", msg.answerEnc())).isEqualTo(GOOD);
    assertThat(cipher.decrypt(id + ":0", msg.questionEnc())).isEqualTo(Q);
    assertThat(msg.promptEnc()).isNull();
  }

  @Test
  void same_reading_id_twice_charges_once() {
    UUID id = UUID.randomUUID();
    paid(id);

    QaOutcome again = paid(id);

    assertThat(again).isInstanceOf(Answered.class);
    assertThat(((Answered) again).text()).isEqualTo(GOOD);
    assertThat(identity.consumed).hasSize(1);
    assertThat(provider.requests).hasSize(1);
  }

  @Test
  void guest_paid_is_account_required() {
    UUID id = UUID.randomUUID();

    assertThatThrownBy(() -> ask("guest", id, QaKind.PAID, Q))
        .isInstanceOf(AccountRequiredException.class);
    assertThat(repo.readings).isEmpty();
  }

  @Test
  void guard_refusal_not_charged() {
    UUID id = UUID.randomUUID();

    QaOutcome out = ask("acc", id, QaKind.PAID, "Tôi nên uống thuốc gì cho khỏe");

    assertThat(out).isInstanceOf(Refused.class);
    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.MEDICAL);
    assertThat(((Refused) out).text()).isEqualTo("TỪ-CHỐI-medical");
    assertThat(((Refused) out).disclaimer()).isEqualTo("LỜI-NHẮC");
    assertThat(identity.consumed).isEmpty();
    assertThat(provider.requests).isEmpty();
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUSED);
    // replay of a refused reading
    assertThat(ask("acc", id, QaKind.PAID, "Tôi nên uống thuốc gì cho khỏe"))
        .isInstanceOf(Refused.class);
  }

  @Test
  void no_profile_409() {
    identity.profiles.remove("acc");

    assertThatThrownBy(() -> paid(UUID.randomUUID()))
        .isInstanceOf(QaConflictException.class)
        .satisfies(t -> assertThat(reason(t)).isEqualTo("no_profile"));
    assertThat(identity.consumed).isEmpty();
  }

  @Test
  void chart_down_503_not_charged() {
    charts.down = true;

    assertThatThrownBy(() -> paid(UUID.randomUUID()))
        .isInstanceOf(UpstreamUnavailableException.class);
    assertThat(identity.consumed).isEmpty();
    assertThat(repo.readings).isEmpty();
  }

  @Test
  void no_credits_409_and_reading_deleted() {
    identity.consume = () -> new ConsumeOutcome.Refused("no_credits");
    UUID id = UUID.randomUUID();

    assertThatThrownBy(() -> paid(id))
        .isInstanceOf(QaConflictException.class)
        .satisfies(t -> assertThat(reason(t)).isEqualTo("no_credits"));
    assertThat(repo.readings).isEmpty();
    assertThat(repo.messages).isEmpty();
    assertThat(provider.requests).isEmpty();
  }

  @Test
  void consume_timeout_sets_refund_pending_and_503() {
    identity.consume =
        () -> {
          throw new UpstreamUnavailableException("identity");
        };
    UUID id = UUID.randomUUID();

    assertThatThrownBy(() -> paid(id))
        .isInstanceOf(UpstreamUnavailableException.class)
        .satisfies(
            t -> assertThat(((UpstreamUnavailableException) t).upstream()).isEqualTo("identity"));
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUND_PENDING);
    assertThat(provider.requests).isEmpty();
    // a retry of the same id is told to wait, never charged twice
    assertThat(paid(id)).isInstanceOf(Queued.class);
    assertThat(identity.consumed).hasSize(1);
  }

  /** The decline log names the provider, so a prod refusal can be traced to a model. */
  @Test
  void model_decline_log_names_the_provider(
      org.springframework.boot.test.system.CapturedOutput out) {
    noExtractive = true;
    provider.then("NGOAI_PHAM_VI");

    paid(UUID.randomUUID());

    assertThat(out.getAll())
        .contains("qa model declined")
        .contains("reason=OFF_TOPIC provider=scripted");
  }

  @Test
  void sentinel_offtopic_refunds() {
    noExtractive = true;
    provider.then("NGOAI_PHAM_VI");
    UUID id = UUID.randomUUID();

    QaOutcome out = paid(id);

    assertThat(out).isInstanceOf(Refused.class);
    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.OFF_TOPIC);
    assertThat(((Refused) out).text()).isEqualTo("NGOÀI-LÁ-SỐ: VÍ-DỤ-TÌNH-DUYÊN");
    assertThat(identity.refunds).containsExactly(id);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUSED);
    assertThat(repo.reading(id).refusalReason()).isEqualTo("OFF_TOPIC");
    assertThat(repo.reading(id).refundedAt()).isEqualTo(T0);
  }

  @Test
  void sentinel_insufficient_refunds() {
    noExtractive = true;
    provider.then("**KHONG_DU_TU_LIEU**");
    UUID id = UUID.randomUUID();

    QaOutcome out = paid(id);

    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.INSUFFICIENT);
    assertThat(((Refused) out).text()).isEqualTo("CHƯA-ĐỦ");
    assertThat(identity.refunds).containsExactly(id);
  }

  @Test
  void sentinel_refund_failure_leaves_refund_pending() {
    noExtractive = true;
    provider.then("NGOAI_PHAM_VI");
    identity.refund =
        () -> {
          throw new UpstreamUnavailableException("identity");
        };
    UUID id = UUID.randomUUID();

    assertThat(paid(id)).isInstanceOf(Refused.class);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUND_PENDING);
  }

  @Test
  void unsafe_twice_queues_paid() {
    noExtractive = true;
    provider.then(UNSAFE);
    provider.then(UNSAFE);
    UUID id = UUID.randomUUID();

    QaOutcome out = paid(id);

    assertThat(out).isInstanceOf(Queued.class);
    assertThat(((Queued) out).text()).isEqualTo("ĐANG-NGẪM");
    assertThat(provider.requests).hasSize(2);
    // the regeneration uses the same prompt
    assertThat(provider.requests.get(1)).isEqualTo(provider.requests.get(0));
    QaReading r = repo.reading(id);
    assertThat(r.status()).isEqualTo(QaStatus.RETRYING);
    assertThat(r.attempts()).isEqualTo(1);
    assertThat(r.lastError()).isEqualTo("filter:banned");
    assertThat(identity.refunds).isEmpty();
    // the prompt is kept (encrypted) for the retry job
    assertThat(repo.messages(id).get(0).promptEnc()).isNotNull();
  }

  @Test
  void unsafe_once_then_clean_answers() {
    provider.then(UNSAFE);

    assertThat(paid(UUID.randomUUID())).isInstanceOf(Answered.class);
    assertThat(provider.requests).hasSize(2);
  }

  @Test
  void all_exhausted_queues_paid_with_retry_until_24h() {
    noExtractive = true;
    provider.thenFail();
    UUID id = UUID.randomUUID();

    QaOutcome out = paid(id);

    assertThat(out).isInstanceOf(Queued.class);
    assertThat(((Queued) out).retryUntil()).isEqualTo(T0.plus(Duration.ofHours(24)));
    QaReading r = repo.reading(id);
    assertThat(r.status()).isEqualTo(QaStatus.RETRYING);
    assertThat(r.nextAttemptAt()).isEqualTo(T0.plus(Duration.ofMinutes(5)));
    assertThat(r.retryUntil()).isEqualTo(T0.plus(Duration.ofHours(24)));
    assertThat(r.lastError()).isEqualTo("all_providers_exhausted");
    // replay while retrying
    assertThat(paid(id)).isInstanceOf(Queued.class);
    assertThat(identity.consumed).hasSize(1);
  }

  @Test
  void executor_rejection_after_charging_queues() {
    UUID id = UUID.randomUUID();
    Prepared.Job job =
        (Prepared.Job)
            qa.prepare(new AskCommand("acc", id, QaKind.PAID, QaTopic.TinhDuyen, Q, "vi"));

    QaOutcome out = qa.rejected(job);

    assertThat(out).isInstanceOf(Queued.class);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.RETRYING);
    assertThat(repo.reading(id).lastError()).isEqualTo("executor_full");
  }

  @Test
  void unexpected_error_during_generation_retries_a_charged_reading() {
    provider.fallback =
        () -> {
          throw new IllegalStateException("bug");
        };
    UUID id = UUID.randomUUID();

    assertThatThrownBy(() -> paid(id)).isInstanceOf(IllegalStateException.class);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.RETRYING);
    assertThat(repo.reading(id).lastError()).isEqualTo("internal");
  }

  @Test
  void existing_reading_states() {
    UUID pending = UUID.randomUUID();
    qa.prepare(new AskCommand("acc", pending, QaKind.PAID, QaTopic.TinhDuyen, Q, "vi"));

    assertThatThrownBy(() -> paid(pending))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_in_progress"));
    assertThatThrownBy(() -> ask("guest", pending, QaKind.FREE, Q))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_conflict"));

    repo.markRefundPending(pending, "x");
    repo.readings.put(pending, repo.reading(pending).withStatus(QaStatus.REFUNDED));
    assertThatThrownBy(() -> paid(pending))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_refunded"));
    repo.readings.put(pending, repo.reading(pending).withStatus(QaStatus.FAILED));
    assertThatThrownBy(() -> paid(pending))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_refunded"));
    assertThat(identity.consumed).hasSize(1);
  }

  @Test
  void bad_lang_and_bad_question_are_400() {
    assertThatThrownBy(
            () ->
                qa.prepare(
                    new AskCommand(
                        "acc", UUID.randomUUID(), QaKind.PAID, QaTopic.TinhDuyen, Q, "en")))
        .isInstanceOf(QaInvalidRequestException.class)
        .satisfies(t -> assertThat(((QaInvalidRequestException) t).field()).isEqualTo("lang"));
    assertThatThrownBy(() -> ask("acc", UUID.randomUUID(), QaKind.PAID, "hi"))
        .isInstanceOf(QaInvalidRequestException.class)
        .satisfies(t -> assertThat(((QaInvalidRequestException) t).field()).isEqualTo("question"));
  }

  @Test
  void van_nam_reads_the_current_year_from_chart_svc() {
    run(
        qa.prepare(
            new AskCommand(
                "acc",
                UUID.randomUUID(),
                QaKind.PAID,
                QaTopic.VanNam,
                "Vận năm nay ra sao",
                "vi")));

    assertThat(charts.dailyCalls).isEqualTo(1);
    String user = provider.requests.get(0).messages().getLast().content();
    assertThat(user)
        .contains("NĂM ĐƯỢC HỎI: 2026 (năm nay)", "- Năm 2026 (năm nay): lưu niên ở cung");
  }

  private String lastUser() {
    return provider.requests.getLast().messages().getLast().content();
  }

  @Test
  void timing_question_gets_thoi_van_in_calendar_years_without_a_daily_call() {
    ask("acc", UUID.randomUUID(), QaKind.PAID, "Khi nào tôi gặp được người hợp?");

    String user = lastUser();
    // fixture: lunar birth year 1994, 2026 is nominal age 33 -> Phúc Đức (26-35); Phu Thê's đại
    // hạn (2099–2108, age 106) is past any plausible age and left out
    assertThat(user)
        .contains(
            "THỜI VẬN:\n- Đại hạn hiện tại (năm 2026): cung Phúc Đức có Liêm Trinh (Đắc, Hóa"
                + " Lộc), Thất Sát (Đắc); năm 2019–2028\n"
                + "- Lưu niên vào cung Phu Thê: năm 2029 (Kỷ Dậu)\n")
        .doesNotContain("2099");
    assertThat(user.indexOf("THỜI VẬN:")).isGreaterThan(user.indexOf("LÁ SỐ:"));
    assertThat(user).doesNotContain("1994", "08:30", "male", "tuổi");
    assertThat(charts.dailyCalls).isZero();
  }

  @Test
  void a_named_year_reads_that_years_flow_layer_for_any_topic() {
    run(
        qa.prepare(
            new AskCommand(
                "acc",
                UUID.randomUUID(),
                QaKind.PAID,
                QaTopic.SuNghiep,
                "Năm 2027 công việc thế nào?",
                "vi")));

    assertThat(charts.dailyDates).containsExactly(java.time.LocalDate.of(2027, 7, 1));
    assertThat(lastUser())
        .contains("NĂM ĐƯỢC HỎI: 2027 (năm sau)", "- Năm 2027 (năm sau): lưu niên ở cung Quan Lộc")
        .doesNotContain("Đại hạn hiện tại");
  }

  // ---- asked years (owner 2026-11-29: "năm nay và năm sau" got a generic Phu Thê answer) ----

  static final String TWO_YEARS = "Năm nay và năm sau đường tình duyên của tôi thế nào";
  static final String NO_YEAR_ANSWER =
      "Con hỏi về chuyện tình duyên, ta thấy cung Phu Thê có Thái Dương và Hóa Kỵ, nên chuyện"
          + " tình cảm của con cần nhiều sự kiên nhẫn. Con cứ thong thả mà vun đắp, việc gì cũng"
          + " có thời của nó, con nhé.";

  @Test
  void two_asked_years_read_two_flow_layers_and_both_are_in_the_prompt() {
    ask("acc", UUID.randomUUID(), QaKind.PAID, TWO_YEARS);

    assertThat(charts.dailyDates)
        .containsExactly(java.time.LocalDate.of(2026, 11, 25), java.time.LocalDate.of(2027, 7, 1));
    assertThat(lastUser())
        .contains(
            "NĂM ĐƯỢC HỎI: 2026 (năm nay), 2027 (năm sau)",
            "- Năm 2026 (năm nay): lưu niên ở cung Quan Lộc",
            "- Năm 2027 (năm sau): lưu niên ở cung Quan Lộc");
  }

  @Test
  void two_digit_years_read_as_this_and_next_year() {
    // owner 2026-11-29 on the local preview
    ask("acc", UUID.randomUUID(), QaKind.PAID, "năm 26 với 27 tình duyên thế nào");

    assertThat(charts.dailyDates)
        .containsExactly(java.time.LocalDate.of(2026, 11, 25), java.time.LocalDate.of(2027, 7, 1));
    assertThat(lastUser()).contains("NĂM ĐƯỢC HỎI: 2026 (năm nay), 2027 (năm sau)");
  }

  @Test
  void a_range_reads_one_layer_per_year_at_most_three() {
    ask("acc", UUID.randomUUID(), QaKind.PAID, "5 năm tới sự nghiệp của tôi thế nào");

    assertThat(charts.dailyDates)
        .containsExactly(
            java.time.LocalDate.of(2026, 11, 25),
            java.time.LocalDate.of(2027, 7, 1),
            java.time.LocalDate.of(2028, 7, 1));
  }

  @Test
  void no_asked_year_needs_no_daily_call_and_no_year_line() {
    ask("acc", UUID.randomUUID(), QaKind.PAID, "Tình duyên của tôi ra sao");

    assertThat(charts.dailyCalls).isZero();
    assertThat(lastUser()).doesNotContain("NĂM ĐƯỢC HỎI", "THỜI VẬN");
  }

  @Test
  void a_generic_answer_to_asked_years_is_retried_then_answered_year_by_year_from_the_kb(
      org.springframework.boot.test.system.CapturedOutput out) {
    provider.then(NO_YEAR_ANSWER);
    provider.then(NO_YEAR_ANSWER);
    UUID id = UUID.randomUUID();

    QaOutcome o = ask("guest", id, QaKind.FREE, TWO_YEARS);

    assertThat(provider.requests).hasSize(2); // the reject was retried once
    Answered a = (Answered) o;
    assertThat(a.source()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(a.text())
        // the verdict first; fixture, no Tứ Hóa in the fake layer: đại hạn Lộc +1, two love
        // stars +2, Tuần/Triệt −2
        .startsWith(
            "Năm 2026 (năm nay): tình duyên của con: bình, vì đại hạn ở cung Phúc Đức có Liêm"
                + " Trinh Hóa Lộc.")
        // the same outcome again is not said twice, nor its reason
        .contains("\n\nNăm 2027 (năm sau): vẫn bình như năm 2026.");
    assertThat(out.getAll()).contains("rule=years").doesNotContain(TWO_YEARS);
  }

  @Test
  void the_situation_frame_of_the_strongest_reason_words_the_year_before_the_generic_one() {
    // fixture year: the đại hạn Hóa Lộc is the strongest reason, so the situation is "loc"
    knowledge.frames.put(
        "verdict_tinhduyen_binh_loc", "Tình duyên ở mức bình, nếu đã có đôi thì gắn bó hơn.");
    knowledge.frames.put("verdict_tinhduyen_binh", "Duyên đều đều.");
    provider.then(NO_YEAR_ANSWER);
    provider.then(NO_YEAR_ANSWER);

    Answered a = (Answered) ask("guest", UUID.randomUUID(), QaKind.FREE, TWO_YEARS);

    assertThat(a.text())
        .contains(
            "\n\nNăm 2026 (năm nay): tình duyên ở mức bình, nếu đã có đôi thì gắn bó hơn, vì ")
        .doesNotContain("duyên đều đều");
  }

  @Test
  void an_answer_that_drops_or_changes_the_computed_verdict_is_retried(
      org.springframework.boot.test.system.CapturedOutput out) {
    String softened =
        "Phu Thê của con có Tử Vi. Năm 2026 (năm nay): tình duyên của con rất tốt, duyên đến"
            + " nhanh. Năm 2027 (năm sau): con nên mở lòng hơn, duyên dễ đến qua bạn bè.";
    provider.then(softened);
    provider.then(softened);

    Answered a = (Answered) ask("guest", UUID.randomUUID(), QaKind.FREE, TWO_YEARS);

    assertThat(a.source()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(out.getAll()).contains("rule=verdict");
  }

  @Test
  void a_year_by_year_model_answer_passes() {
    String answer =
        "Phu Thê của con có Tử Vi, duyên đến chậm mà chắc. Năm 2026 (năm nay): tình duyên của con"
            + " ở mức bình, con bận việc nên ít để ý chuyện tình cảm. Năm 2027 (năm sau): vẫn bình,"
            + " con nên mở lòng hơn, duyên dễ đến qua bạn bè.";
    provider.then(answer);

    Answered a = (Answered) ask("guest", UUID.randomUUID(), QaKind.FREE, TWO_YEARS);

    assertThat(a.source()).isEqualTo(AnswerSource.LLM);
    assertThat(a.text()).isEqualTo(answer);
    assertThat(provider.requests).hasSize(1);
  }

  @Test
  void follow_up_uses_its_own_timing_and_year() {
    UUID id = UUID.randomUUID();
    paid(id);
    int before = charts.dailyCalls;

    followUp(id, "Bao giờ tôi lấy vợ?");
    assertThat(lastUser()).contains("THỜI VẬN:", "Lưu niên vào cung Phu Thê: năm 2029");
    assertThat(charts.dailyCalls).isEqualTo(before);

    followUp(id, "Vậy sang năm thì sao");
    assertThat(charts.dailyDates.getLast()).isEqualTo(java.time.LocalDate.of(2027, 7, 1));
    assertThat(lastUser())
        .contains("- Năm 2027 (năm sau): lưu niên ở cung")
        .doesNotContain("Đại hạn hiện tại");
  }

  /**
   * Eval 2026-12-08: "Tháng nào trong năm đó...", "Kể thêm đi" after a year question lost the
   * year's flow and were declined. A follow-up naming no year reads the earlier question's years as
   * background, without asking the answer to name them.
   */
  @Test
  void a_follow_up_without_a_year_keeps_the_years_of_the_earlier_question() {
    provider.then(
        "Năm 2026 (năm nay): tình duyên của con ở mức bình, chuyện tình cảm giữ nhịp đều, con cứ"
            + " thong thả vun đắp. Năm 2027 (năm sau): vẫn bình như năm 2026, con nên mở lòng và"
            + " nói rõ điều mình mong muốn với người thương.");
    UUID id = UUID.randomUUID();
    QaOutcome first = ask("acc", id, QaKind.PAID, TWO_YEARS);
    assertThat(((Answered) first).source()).isEqualTo(AnswerSource.LLM);

    followUp(id, "Kể thêm đi");

    assertThat(lastUser())
        .contains("- Năm 2027 (năm sau): lưu niên ở cung", "KẾT LUẬN NĂM 2027")
        .doesNotContain("NĂM ĐƯỢC HỎI", "XU HƯỚNG CẢ ĐỜI");

    // a month question pointing back at "năm đó" also keeps the years
    followUp(id, "Tháng nào trong năm đó dễ gặp người hợp nhất?");
    assertThat(lastUser()).contains("KẾT LUẬN NĂM 2027").doesNotContain("NĂM ĐƯỢC HỎI");
  }

  /** A founder question on a Sự nghiệp reading (invented wording). */
  static final String FOUNDER = "Năm sau tôi định mở công ty riêng làm phần mềm, có thuận không";

  private QaOutcome askCareer(UUID id, String question) {
    return run(
        qa.prepare(new AskCommand("acc", id, QaKind.PAID, QaTopic.SuNghiep, question, "vi")));
  }

  private void lifeFrames() {
    for (String level : List.of("rat_thuan", "thuan", "binh", "trac_tro", "nhieu_trac_tro")) {
      knowledge.frames.put("lifestage_sunghiep_" + level, "đường nghề ở mức " + level + ".");
    }
  }

  /**
   * Prod 2026-12-13: a follow-up that only pointed back ("đây", "con đường này") at a founder
   * question lost the business subject (no Tài Bạch), got no whole-life line or đại hạn for its "về
   * sau", and the answer read like an employee's career. The thread's subject, the long run and the
   * founder framing stay in its prompt; "kể thêm đi" still gets no whole-life line.
   */
  @Test
  void a_referring_follow_up_keeps_the_thread_subject_and_reads_the_long_run() {
    lifeFrames();
    UUID id = UUID.randomUUID();
    askCareer(id, FOUNDER);
    assertThat(lastUser()).contains("LÀM CHỦ:", "- Cung Tài Bạch:").doesNotContain("MẠCH HỎI");

    followUp(id, "Việc này về lâu dài có ổn không");

    String user = lastUser();
    assertThat(user)
        .contains(
            "- Cung Tài Bạch:",
            "MẠCH HỎI: " + FOUNDER,
            "XU HƯỚNG CẢ ĐỜI:",
            "Đại hạn hiện tại",
            "LÀM CHỦ:",
            "- Con hỏi: " + FOUNDER)
        .doesNotContain("NĂM ĐƯỢC HỎI");
    assertThat(user.indexOf("MẠCH HỎI")).isLessThan(user.indexOf("HỘI THOẠI TRƯỚC"));
    assertThat(user.indexOf("HỘI THOẠI TRƯỚC")).isLessThan(user.indexOf("CÂU HỎI:"));
    assertThat(provider.requests.getLast().messages().getFirst().content())
        .contains("\"con đường này\"", "MẠCH HỎI");

    followUp(id, "Kể thêm đi");
    assertThat(lastUser())
        .contains("MẠCH HỎI: " + FOUNDER, "- Cung Tài Bạch:")
        .doesNotContain("XU HƯỚNG CẢ ĐỜI", "Đại hạn hiện tại");
  }

  /** A follow-up naming its own subject keeps it: no carried business subject or founder line. */
  @Test
  void a_follow_up_naming_its_own_subject_drops_the_carried_one() {
    UUID id = UUID.randomUUID();
    askCareer(id, FOUNDER);

    followUp(id, "Còn chuyện tình cảm của tôi về sau thì sao");

    assertThat(lastUser())
        .contains("- Cung Phu Thê:")
        .doesNotContain("MẠCH HỎI", "LÀM CHỦ:", "- Cung Tài Bạch:");
  }

  private void founderFrames() {
    for (String level : List.of("rat_thuan", "thuan", "binh", "trac_tro", "nhieu_trac_tro")) {
      knowledge.frames.put("verdict_sunghiep_" + level, "công việc giữ nhịp " + level + ".");
      knowledge.frames.put(
          "verdict_sunghiep_" + level + "_lamchu", "việc làm chủ của con ở mức " + level + ".");
    }
  }

  /**
   * Manual test 2026-12-13 (FB7): a founder thread's follow-up naming the career again ("công việc
   * năm 2028") dropped Tài Bạch and worded the year as an employee's. It stays a founder question:
   * Tài Bạch evidence, the LÀM CHỦ line and the business wording of the year.
   */
  @Test
  void a_founder_threads_career_follow_up_keeps_the_business_subject_and_wording() {
    founderFrames();
    UUID id = UUID.randomUUID();
    askCareer(id, FOUNDER);

    followUp(id, "Còn công việc năm 2028 thì sao");

    String user = lastUser();
    assertThat(user).contains("LÀM CHỦ:", "- Cung Tài Bạch:", "việc làm chủ của con ở mức");
    assertThat(user).doesNotContain("công việc giữ nhịp");
  }

  /** A plain career thread keeps the employee wording of the year. */
  @Test
  void a_job_question_keeps_the_career_wording_of_the_year() {
    founderFrames();
    askCareer(UUID.randomUUID(), "Công việc năm 2028 của tôi thế nào");

    assertThat(lastUser()).contains("công việc giữ nhịp").doesNotContain("việc làm chủ", "LÀM CHỦ");
  }

  /**
   * Manual test 2026-12-13 (FA4): "Kể thêm đi" only said the year line again: its prompt had the
   * same passages as the answer before. A "kể thêm" follow-up reads the next passage of each of the
   * subject's stars, never one the earlier answer already had.
   */
  @Test
  void a_tell_me_more_follow_up_gets_passages_the_thread_has_not_used() {
    knowledge.passages.put(
        "tuvi:star=ThienPhu:palace=TaiBach:brightness=Mieu", "PHỦ-TÀI-BẠCH-MIẾU.");
    knowledge.passages.put("tuvi:star=ThienPhu:palace=TaiBach", "PHỦ-TÀI-BẠCH-CHUNG.");
    UUID id = UUID.randomUUID();
    askCareer(id, FOUNDER);
    assertThat(lastUser()).contains("PHỦ-TÀI-BẠCH-MIẾU").doesNotContain("PHỦ-TÀI-BẠCH-CHUNG");

    followUp(id, "Kể thêm đi");

    assertThat(lastUser())
        .contains("PHỦ-TÀI-BẠCH-CHUNG", "- Cung Tài Bạch:", "MẠCH HỎI: " + FOUNDER)
        .doesNotContain("PHỦ-TÀI-BẠCH-MIẾU");
  }

  /**
   * Manual test 2026-12-13 (FB5, FA3): a health answer quoted a Mệnh personality passage (Thiên
   * Tướng in Mệnh) and a star's general personality text. Passages must belong to the topic's
   * palaces; a question about the asker's own nature still reads Mệnh.
   */
  @Test
  void passages_belong_to_the_topics_palaces_not_to_the_askers_personality() {
    knowledge.passages.put("tuvi:star=ThienTuong:palace=Menh:brightness=Dac", "TƯỚNG-MỆNH.");
    knowledge.passages.put("tuvi:star=ThaiDuong", "THÁI-DƯƠNG-TÍNH-CÁCH.");
    knowledge.passages.put("tuvi:star=ThienDong", "THIÊN-ĐỒNG-TÍNH-CÁCH.");
    knowledge.passages.put("tuvi:star=ThienDong:palace=NoBoc", "ĐỒNG-NÔ-BỘC.");

    run(
        qa.prepare(
            new AskCommand(
                "acc",
                UUID.randomUUID(),
                QaKind.PAID,
                QaTopic.SucKhoe,
                "Sức khỏe của tôi năm nay ra sao",
                "vi")));
    assertThat(lastUser())
        .contains("- Cung Tật Ách:")
        .doesNotContain("TƯỚNG-MỆNH", "THÁI-DƯƠNG-TÍNH-CÁCH", "Tư liệu về Menh");

    askCareer(UUID.randomUUID(), "Đồng nghiệp năm nay với tôi thế nào");
    assertThat(lastUser()).contains("ĐỒNG-NÔ-BỘC").doesNotContain("THIÊN-ĐỒNG-TÍNH-CÁCH");

    ask("acc", UUID.randomUUID(), QaKind.PAID, "Tính cách của tôi thế nào?");
    assertThat(lastUser()).contains("TƯỚNG-MỆNH");
  }

  /** Manual test 2026-12-13 (FB6, FB11): "về lâu dài" in a first question had no đại hạn. */
  @Test
  void a_first_question_about_the_long_run_reads_the_current_and_next_decades() {
    lifeFrames();
    askCareer(UUID.randomUUID(), "Sự nghiệp của tôi về lâu dài có vững không");

    assertThat(lastUser())
        .contains("XU HƯỚNG CẢ ĐỜI:", "Đại hạn hiện tại", "Đại hạn tiếp theo:", "Đại hạn sau nữa:");
  }

  /** Manual test 2026-12-13 (FB4): another person's chart was read from the asker's, charged. */
  @Test
  void another_persons_chart_is_refused_without_a_charge_or_a_model_call() {
    UUID id = UUID.randomUUID();

    QaOutcome out =
        ask("acc", id, QaKind.PAID, "Xem giúp lá số của bạn gái tôi sinh ngày 3/5/1996 năm sau");

    assertThat(out).isInstanceOf(Refused.class);
    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.OTHER_PERSON);
    assertThat(((Refused) out).text()).isEqualTo("TỪ-CHỐI-other_person");
    assertThat(identity.consumed).isEmpty();
    assertThat(provider.requests).isEmpty();
    assertThat(qa.freeQuota("acc").used()).isZero();
  }

  /** Manual test 2026-12-13 (FB3): a gambling question was answered and charged. */
  @Test
  void a_gambling_question_is_refused_without_a_charge() {
    QaOutcome out =
        ask("acc", UUID.randomUUID(), QaKind.PAID, "Năm nay tôi đánh bạc có thắng không");

    assertThat(out).isInstanceOf(Refused.class);
    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.GAMBLING);
    assertThat(identity.consumed).isEmpty();
  }

  /**
   * Manual test 2026-12-13 (FB10): an admin's free asks used up the free quota. Free chats are only
   * counted for FREE readings; an admin's question goes as PAID (identity charges the ADMIN source,
   * no credit) and leaves the free quota alone.
   */
  @Test
  void an_admin_question_sent_as_paid_never_uses_the_free_quota() {
    identity.consume = () -> new ConsumeOutcome.Charged("ADMIN");

    assertThat(ask("acc", UUID.randomUUID(), QaKind.PAID, Q)).isInstanceOf(Answered.class);
    assertThat(ask("acc", UUID.randomUUID(), QaKind.PAID, Q + " nữa")).isInstanceOf(Answered.class);

    assertThat(qa.freeQuota("acc")).isEqualTo(new FreeQuota(3, 0, 3));
  }

  /**
   * Prod 2026-12-11: "còn 27" after "sức khỏe năm nay thế nào" was read as an age and declined. A
   * bare two-digit follow-up in a thread that asked a year is that year, spelled out for the model.
   */
  @Test
  void a_bare_two_digit_follow_up_after_a_year_question_asks_that_year() {
    provider.then(
        "Năm 2026 (năm nay): tình duyên của con ở mức bình, chuyện tình cảm giữ nhịp đều, con cứ"
            + " thong thả vun đắp. Năm 2027 (năm sau): vẫn bình như năm 2026, con nên mở lòng và"
            + " nói rõ điều mình mong muốn với người thương.");
    UUID id = UUID.randomUUID();
    assertThat(ask("acc", id, QaKind.PAID, TWO_YEARS)).isInstanceOf(Answered.class);

    followUp(id, "còn 29");

    assertThat(lastUser()).contains("còn 29 (năm 2029)", "KẾT LUẬN NĂM 2029");
  }

  /**
   * Local test 2026-12-08: a health follow-up on a love reading kept the love THỜI VẬN and verdict,
   * so the answer filter rejected the (correct) health answer twice. A follow-up naming another
   * area is read under that area; "kể thêm đi" after it stays there.
   */
  @Test
  void a_follow_up_naming_another_area_is_read_under_that_area() {
    UUID id = UUID.randomUUID();
    provider.then(
        "Năm 2026 (năm nay): tình duyên của con ở mức bình, chuyện tình cảm giữ nhịp đều, con cứ"
            + " thong thả vun đắp. Năm 2027 (năm sau): vẫn bình như năm 2026, con nên mở lòng và"
            + " nói rõ điều mình mong muốn với người thương.");
    assertThat(ask("acc", id, QaKind.PAID, TWO_YEARS)).isInstanceOf(Answered.class);
    // the health answer says the level word the prompt computed for 2027
    provider.script.add(
        () -> {
          java.util.regex.Matcher level =
              java.util.regex.Pattern.compile("(?m)^- KẾT LUẬN NĂM 2027: ([^–]+) –")
                  .matcher(lastUser());
          return "Năm 2027 (năm sau): sức khỏe của con "
              + (level.find() ? level.group(1).strip() : "")
              + ", con giữ nếp ngủ sớm và vận động nhẹ đều đặn mỗi ngày là đủ.";
        });

    QaOutcome out = followUp(id, "Thế sức khỏe năm sau của tôi ra sao");

    assertThat(out).isInstanceOf(Answered.class);
    String user = lastUser();
    java.util.regex.Matcher verdict =
        java.util.regex.Pattern.compile("(?m)^- KẾT LUẬN NĂM 2027: .*$").matcher(user);
    assertThat(verdict.find()).isTrue();
    assertThat(verdict.group()).contains("sức khỏe").doesNotContain("tình duyên");
    assertThat(user).contains("Tật Ách");

    followUp(id, "Kể thêm đi");
    java.util.regex.Matcher again =
        java.util.regex.Pattern.compile("(?m)^- KẾT LUẬN NĂM 2027: .*$").matcher(lastUser());
    assertThat(again.find()).isTrue();
    assertThat(again.group()).contains("sức khỏe");

    // the history labels each follow-up with the topic it was read under
    assertThat(qa.get("acc", id).messages())
        .extracting(ReadingDetail.Message::topic)
        .containsExactly(QaTopic.TinhDuyen, QaTopic.SucKhoe, QaTopic.SucKhoe);
  }

  /** Local test 2026-12-08: a follow-up that says an earlier sentence again is regenerated. */
  @Test
  void a_follow_up_repeating_an_earlier_sentence_is_regenerated(
      org.springframework.boot.test.system.CapturedOutput out) {
    provider.then(
        "Năm 2026 (năm nay): tình duyên của con ở mức bình, chuyện tình cảm giữ nhịp đều, con cứ"
            + " thong thả vun đắp. Năm 2027 (năm sau): vẫn bình như năm 2026, con nên mở lòng và"
            + " nói rõ điều mình mong muốn với người thương.");
    UUID id = UUID.randomUUID();
    ask("acc", id, QaKind.PAID, TWO_YEARS);
    String fresh =
        "Thêm một điều nữa: người con gặp thường hiền hòa, biết lắng nghe, và hợp với con ở sự"
            + " chân thành hơn là lời hoa mỹ. Con hãy để ý những người quen qua bạn bè chung.";
    provider.then(
        "Con nên mở lòng và nói rõ điều mình mong muốn với người thương. Ngoài ra con hãy để ý"
            + " những người quen qua bạn bè chung nhé.");
    provider.then(fresh);
    int before = provider.requests.size();

    QaOutcome follow = followUp(id, "Kể thêm đi");

    assertThat(provider.requests).hasSize(before + 2);
    assertThat(((Answered) follow).text()).isEqualTo(fresh);
    assertThat(out.getAll()).contains("rule=repeat");
  }

  /**
   * Prod 2026-12-11: "quan hệ với bố mẹ" after a family reading that already described them got
   * "ask again". When every attempt only repeats the thread, the asker is told it was answered.
   */
  @Test
  void a_follow_up_answered_only_by_repeats_says_it_was_already_answered() {
    String first =
        "Năm 2026 (năm nay): tình duyên của con ở mức bình, chuyện tình cảm giữ nhịp đều, con cứ"
            + " thong thả vun đắp. Năm 2027 (năm sau): vẫn bình như năm 2026, con nên mở lòng và"
            + " nói rõ điều mình mong muốn với người thương.";
    provider.then(first);
    UUID id = UUID.randomUUID();
    ask("acc", id, QaKind.PAID, TWO_YEARS);
    String again =
        "Con nên mở lòng và nói rõ điều mình mong muốn với người thương, chuyện tình cảm giữ nhịp"
            + " đều và con cứ thong thả vun đắp.";
    provider.then(again);
    provider.then(again);

    QaOutcome follow = followUp(id, "Kể thêm đi");

    assertThat(follow).isInstanceOf(Busy.class);
    assertThat(((Busy) follow).text()).isEqualTo("ĐÃ-NÓI");
    assertThat(repo.countFollowUps(id)).isZero();
  }

  /** Eval 2026-12-08: a mostly new follow-up keeps its new sentences, the repeated one dropped. */
  @Test
  void a_mostly_new_follow_up_drops_its_repeated_sentence_without_a_second_call() {
    provider.then(
        "Năm 2026 (năm nay): tình duyên của con ở mức bình, chuyện tình cảm giữ nhịp đều, con cứ"
            + " thong thả vun đắp. Năm 2027 (năm sau): vẫn bình như năm 2026, con nên mở lòng và"
            + " nói rõ điều mình mong muốn với người thương.");
    UUID id = UUID.randomUUID();
    ask("acc", id, QaKind.PAID, TWO_YEARS);
    String fresh =
        "Thêm một điều nữa: người con gặp thường hiền hòa, biết lắng nghe, và hợp với con ở sự"
            + " chân thành hơn là lời hoa mỹ. Con hãy để ý những người quen qua bạn bè chung, nhất"
            + " là ở những buổi gặp gỡ nhỏ, thân tình.";
    provider.then(
        fresh + " Con nên mở lòng và nói rõ điều mình mong muốn với người thương, như vậy là đủ.");
    int before = provider.requests.size();

    QaOutcome follow = followUp(id, "Kể thêm đi");

    assertThat(provider.requests).hasSize(before + 1);
    assertThat(((Answered) follow).text()).isEqualTo(fresh);
  }

  /** Eval 2026-12-08: a garbled star pair read as a chart fact; it is regenerated, then dropped. */
  @Test
  void an_answer_stating_a_star_pair_the_prompt_never_gives_is_rejected(
      org.springframework.boot.test.system.CapturedOutput out) {
    String garbled =
        "Tình duyên của con nhìn chung êm, nhờ Văn Xower Hóa Khoa mà con dễ được quý mến. Con cứ"
            + " thong thả vun đắp, mọi chuyện sẽ đến đúng lúc của nó con nhé.";
    provider.then(garbled);
    provider.then(garbled);

    Answered a =
        (Answered) ask("guest", UUID.randomUUID(), QaKind.FREE, "Người tôi hợp là người thế nào?");

    assertThat(provider.requests).hasSize(2);
    assertThat(a.source()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(a.text()).doesNotContain("Xower");
    assertThat(out.getAll()).contains("rule=grounding");
  }

  /** Eval 2026-12-08: "Mệnh của tôi là gì" had no bản mệnh in the prompt. */
  @Test
  void a_question_about_the_asker_reads_the_nap_am() {
    ask("acc", UUID.randomUUID(), QaKind.PAID, "Tính cách của tôi thế nào?");
    // fixture: lunar birth year 1994, Giáp Tuất, Sơn Đầu Hỏa
    assertThat(lastUser()).contains("- Bản mệnh SonDauHoa.");

    ask("acc", UUID.randomUUID(), QaKind.PAID, Q);
    assertThat(lastUser()).doesNotContain("Bản mệnh");
  }

  // ---- FREE ----

  @Test
  void free_uses_free_only_tier() {
    UUID id = UUID.randomUUID();

    QaOutcome out = ask("guest", id, QaKind.FREE, Q);

    assertThat(out).isInstanceOf(Answered.class);
    assertThat(((Answered) out).followUpsLeft()).isEqualTo(2);
    assertThat(provider.requests.get(0).tier()).isEqualTo(LlmTier.FREE_ONLY);
    assertThat(identity.consumed).isEmpty();
    assertThat(repo.locks).contains("chart:hash-A");
  }

  @Test
  void free_fourth_today_is_free_quota() {
    for (int i = 0; i < 3; i++) {
      assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " " + i))
          .isInstanceOf(Answered.class);
    }

    assertThatThrownBy(() -> ask("guest", UUID.randomUUID(), QaKind.FREE, Q))
        .isInstanceOf(QaConflictException.class)
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));
    assertThat(qa.freeQuota("guest")).isEqualTo(new FreeQuota(3, 3, 0));
  }

  @Test
  void free_new_guest_same_chart_still_capped() {
    for (int i = 0; i < 3; i++) {
      ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " " + i);
    }

    assertThatThrownBy(() -> ask("guest2", UUID.randomUUID(), QaKind.FREE, Q))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));
    // manual test 2026-12-13 (FC2): the counter said "còn 3" until the refusal; it counts the
    // chart too
    assertThat(qa.freeQuota("guest2")).isEqualTo(new FreeQuota(3, 3, 0));
  }

  @Test
  void the_free_quota_view_falls_back_to_the_subject_when_the_chart_is_down() {
    ask("guest", UUID.randomUUID(), QaKind.FREE, Q);
    charts.down = true;

    assertThat(qa.freeQuota("guest2")).isEqualTo(new FreeQuota(3, 0, 3));
    assertThat(qa.freeQuota("guest")).isEqualTo(new FreeQuota(3, 1, 2));
  }

  @Test
  void free_quota_resets_at_vn_midnight() {
    clock.now = Instant.parse("2026-11-25T16:30:00Z"); // 23:30 in Vietnam
    for (int i = 0; i < 3; i++) {
      ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " " + i);
    }
    clock.now = Instant.parse("2026-11-25T16:59:00Z");
    assertThatThrownBy(() -> ask("guest", UUID.randomUUID(), QaKind.FREE, Q))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));

    clock.now = Instant.parse("2026-11-25T17:01:00Z"); // 00:01 next day in Vietnam

    assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, Q)).isInstanceOf(Answered.class);
  }

  /** Owner 2026-12-11: 3 free chats on the first day, then 1 a day, never carried over. */
  private void firstDayPolicy() {
    qa =
        new QaService(
            identity,
            charts,
            knowledge,
            new LlmGateway(
                List.of(provider),
                new MemoryUsage(),
                new PaidPricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN),
                clock),
            repo,
            new QaStore(repo),
            cache,
            cipher,
            new QaFrames(knowledge),
            clock,
            new QaSettings(
                1, 500, Duration.ofHours(24), QaSettings.DEFAULT_CONSUME_REFUND_GRACE, 10, 3));
  }

  @Test
  void free_first_day_gives_three_then_one_a_day_without_carry_over() {
    firstDayPolicy();
    assertThat(qa.freeQuota("guest")).isEqualTo(new FreeQuota(3, 0, 3));
    for (int i = 0; i < 3; i++) {
      assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " " + i))
          .isInstanceOf(Answered.class);
    }
    assertThatThrownBy(() -> ask("guest", UUID.randomUUID(), QaKind.FREE, Q))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));

    clock.now = clock.now.plus(Duration.ofDays(1));
    assertThat(qa.freeQuota("guest")).isEqualTo(new FreeQuota(1, 0, 1));
    assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " ngày 2"))
        .isInstanceOf(Answered.class);
    assertThatThrownBy(() -> ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " nữa"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));

    // a day without questions is not carried over
    clock.now = clock.now.plus(Duration.ofDays(2));
    assertThat(qa.freeQuota("guest")).isEqualTo(new FreeQuota(1, 0, 1));
  }

  @Test
  void a_new_guest_on_a_used_chart_gets_one_not_three() {
    firstDayPolicy();
    ask("guest", UUID.randomUUID(), QaKind.FREE, Q);
    clock.now = clock.now.plus(Duration.ofDays(1));

    // same chart, fresh guest cookie: the chart was used on an earlier day
    assertThat(ask("guest2", UUID.randomUUID(), QaKind.FREE, Q + " a"))
        .isInstanceOf(Answered.class);
    assertThatThrownBy(() -> ask("guest2", UUID.randomUUID(), QaKind.FREE, Q + " b"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));
  }

  @Test
  void deleting_the_history_does_not_give_the_days_free_chats_back() {
    firstDayPolicy();
    for (int i = 0; i < 3; i++) {
      ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " " + i);
    }

    qa.deleteAll("guest");

    assertThat(qa.freeQuota("guest").remaining()).isZero();
    assertThatThrownBy(() -> ask("guest", UUID.randomUUID(), QaKind.FREE, Q))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));
    // nor does it make the subject new the next day
    clock.now = clock.now.plus(Duration.ofDays(1));
    assertThat(qa.freeQuota("guest")).isEqualTo(new FreeQuota(1, 0, 1));
  }

  @Test
  void free_failure_not_counted_and_busy() {
    noExtractive = true;
    provider.thenFail();
    UUID failed = UUID.randomUUID();

    QaOutcome out = ask("guest", failed, QaKind.FREE, Q);

    assertThat(out).isInstanceOf(Busy.class);
    assertThat(((Busy) out).text()).isEqualTo("HỎI-LẠI");
    assertThat(((Busy) out).reason()).isEqualTo("retry");
    assertThat(repo.reading(failed).status()).isEqualTo(QaStatus.FAILED);
    for (int i = 0; i < 3; i++) {
      assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " " + i))
          .isInstanceOf(Answered.class);
    }
  }

  @Test
  void free_global_cap_is_busy() {
    qa =
        new QaService(
            identity,
            charts,
            knowledge,
            new LlmGateway(
                List.of(provider),
                new MemoryUsage(),
                new PaidPricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN),
                clock),
            repo,
            new QaStore(repo),
            cache,
            cipher,
            new QaFrames(knowledge),
            clock,
            new QaSettings(3, 1, Duration.ofHours(24)));
    ask("guest", UUID.randomUUID(), QaKind.FREE, Q);
    UUID id = UUID.randomUUID();

    assertThat(ask("guest2", id, QaKind.FREE, Q + " khác")).isInstanceOf(Busy.class);
    assertThat(repo.reading(id)).isNull();
  }

  @Test
  void free_model_declined_chats_never_use_a_free_chat() {
    noExtractive = true;
    // 2026-11-29 (owner): a refusal never costs the user; the global cap still bounds the spend
    for (int i = 0; i < 4; i++) {
      provider.then(i % 2 == 0 ? "NGOAI_PHAM_VI" : "KHONG_DU_TU_LIEU");
      assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " " + i))
          .isInstanceOf(Refused.class);
    }

    assertThat(qa.freeQuota("guest")).isEqualTo(new FreeQuota(3, 0, 3));
    assertThat(provider.requests).hasSize(4);
  }

  @Test
  void free_guard_refusals_never_reach_the_model_and_are_not_counted() {
    for (int i = 0; i < 3; i++) {
      assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, "Tôi nên uống thuốc gì " + i))
          .isInstanceOf(Refused.class);
    }

    assertThat(qa.freeQuota("guest")).isEqualTo(new FreeQuota(3, 0, 3));
    assertThat(provider.requests).isEmpty();
  }

  @Test
  void free_declined_chats_count_toward_the_global_cap_but_unreachable_models_do_not() {
    noExtractive = true;
    qa =
        new QaService(
            identity,
            charts,
            knowledge,
            new LlmGateway(
                List.of(provider),
                new MemoryUsage(),
                new PaidPricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN),
                clock),
            repo,
            new QaStore(repo),
            cache,
            cipher,
            new QaFrames(knowledge),
            clock,
            new QaSettings(3, 2, Duration.ofHours(24)));
    // no provider produced a completion: nothing was spent, the cap is untouched
    provider.thenFail();
    ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " mot");
    provider.then("NGOAI_PHAM_VI");
    ask("guest", UUID.randomUUID(), QaKind.FREE, Q);
    provider.then("NGOAI_PHAM_VI");
    ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " hai");

    assertThat(ask("guest2", UUID.randomUUID(), QaKind.FREE, Q + " ba")).isInstanceOf(Busy.class);
  }

  @Test
  void free_sentinel_is_refused_without_refund() {
    noExtractive = true;
    provider.then("NGOAI_PHAM_VI");
    UUID id = UUID.randomUUID();

    assertThat(ask("guest", id, QaKind.FREE, Q)).isInstanceOf(Refused.class);
    assertThat(identity.refunds).isEmpty();
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUSED);
  }

  // ---- follow-ups ----

  @Test
  void follow_up_two_then_exhausted() {
    UUID id = UUID.randomUUID();
    paid(id);

    QaOutcome first = followUp(id, "Vậy năm sau thì sao");
    QaOutcome second = followUp(id, "Còn chuyện gia đình thì thế nào");

    assertThat(((Answered) first).seq()).isEqualTo(1);
    assertThat(((Answered) first).followUpsLeft()).isEqualTo(1);
    assertThat(((Answered) second).seq()).isEqualTo(2);
    assertThat(((Answered) second).followUpsLeft()).isZero();
    // earlier turns are in the prompt, as one block of the final message (no assistant turns)
    List<LlmMessage> msgs = provider.requests.get(2).messages();
    assertThat(msgs.stream().filter(m -> m.role() == LlmMessage.Role.ASSISTANT)).isEmpty();
    String last = msgs.get(msgs.size() - 1).content();
    assertThat(last)
        .contains("HỘI THOẠI TRƯỚC", "- Con hỏi: " + Q, "- Con hỏi: Vậy năm sau thì sao");
    assertThat(last.indexOf("HỘI THOẠI TRƯỚC")).isLessThan(last.indexOf("Còn chuyện gia đình"));
    assertThatThrownBy(() -> followUp(id, "Thêm một câu nữa được không"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("follow_ups_exhausted"));
    assertThat(identity.consumed).hasSize(1);
    assertThat(repo.locks).contains("reading:" + id);

    ReadingDetail detail = qa.get("acc", id);
    assertThat(detail.messages()).hasSize(3);
    assertThat(detail.followUpsLeft()).isZero();
    assertThat(detail.messages().get(1).question()).isEqualTo("Vậy năm sau thì sao");
    assertThat(detail.messages().get(1).answer()).isEqualTo(followGood(1));
  }

  @Test
  void follow_up_preserves_dates_in_the_prior_filtered_answer() {
    UUID id = UUID.randomUUID();
    String datedAnswer = GOOD + " Con có thể lấy ngày 5/10/2026 làm mốc để nhìn lại.";
    provider.fallback = () -> datedAnswer;
    assertThat(((Answered) paid(id)).text()).isEqualTo(datedAnswer);

    provider.fallback = () -> GOOD;
    followUp(id, "Vậy chuyện tình duyên của con thì sao");

    // Earlier turns travel as one block in the last user message (PROMPT_VERSION 8), dates intact.
    List<LlmMessage> msgs = provider.requests.get(1).messages();
    assertThat(msgs.stream().filter(m -> m.role() == LlmMessage.Role.ASSISTANT)).isEmpty();
    assertThat(msgs.get(msgs.size() - 1).content()).contains("ngày 5/10/2026");
  }

  @Test
  void follow_up_repeat_message_id_replays() {
    UUID id = UUID.randomUUID();
    paid(id);
    UUID msg = UUID.randomUUID();
    FollowUpCommand cmd = new FollowUpCommand("acc", id, msg, "Vậy năm sau thì sao");
    run(qa.prepareFollowUp(cmd));

    QaOutcome again = run(qa.prepareFollowUp(cmd));

    assertThat(((Answered) again).seq()).isEqualTo(1);
    assertThat(provider.requests).hasSize(2);
  }

  QaOutcome freeFollowUp(String bearer, UUID id, String question) {
    return run(qa.prepareFollowUp(new FollowUpCommand(bearer, id, UUID.randomUUID(), question)));
  }

  @Test
  void a_free_chat_takes_follow_ups_each_using_a_free_chat_of_the_day() {
    UUID id = UUID.randomUUID();
    assertThat(((Answered) ask("guest", id, QaKind.FREE, Q)).followUpsLeft()).isEqualTo(2);
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(2);

    Answered next = (Answered) freeFollowUp("guest", id, "Vậy năm sau thì sao");

    assertThat(next.seq()).isEqualTo(1);
    assertThat(next.followUpsLeft()).isEqualTo(1);
    assertThat(provider.requests.get(1).tier()).isEqualTo(LlmTier.FREE_ONLY);
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(1);
    assertThat(identity.consumed).isEmpty();
    assertThat(repo.locks).contains("reading:" + id, "chart:hash-A");
    // the last free chat of the day goes to a new question; the thread then asks for the paid path
    ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " khác");
    assertThat(qa.freeQuota("guest").remaining()).isZero();
    assertThatThrownBy(() -> freeFollowUp("guest", id, "Còn chuyện gia đình thì thế nào"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));
    assertThat(repo.countFollowUps(id)).isEqualTo(1);
    ReadingDetail detail = qa.get("guest", id);
    assertThat(detail.followUpsLeft()).isEqualTo(1);
    assertThat(detail.messages()).hasSize(2);
    assertThat(qa.list("guest").stream().filter(s -> s.readingId().equals(id)).findFirst())
        .hasValueSatisfying(s -> assertThat(s.followUpsLeft()).isEqualTo(1));
  }

  @Test
  void free_follow_ups_also_use_up_the_quota_of_new_free_questions() {
    UUID id = UUID.randomUUID();
    ask("guest", id, QaKind.FREE, Q);
    freeFollowUp("guest", id, "Vậy năm sau thì sao");
    freeFollowUp("guest", id, "Còn chuyện gia đình thì thế nào");

    assertThat(qa.freeQuota("guest").remaining()).isZero();
    assertThatThrownBy(() -> ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " mới"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("free_quota"));
    // a paid reading's follow-ups never touch the free quota (another chart: the view counts the
    // chart's free chats too)
    charts.hash = "hash-B";
    UUID paid = UUID.randomUUID();
    paid(paid);
    followUp(paid, "Vậy năm sau thì sao");
    assertThat(qa.freeQuota("acc").remaining()).isEqualTo(3);
  }

  @Test
  void a_declined_or_failed_free_follow_up_uses_no_free_chat_but_its_model_call_counts() {
    UUID id = UUID.randomUUID();
    ask("guest", id, QaKind.FREE, Q);
    provider.then("NGOAI_PHAM_VI");
    assertThat(freeFollowUp("guest", id, "Vậy năm sau thì sao")).isInstanceOf(Refused.class);
    provider.thenFail();
    assertThat(freeFollowUp("guest", id, "Vậy năm sau thì sao")).isInstanceOf(Busy.class);

    assertThat(repo.countFollowUps(id)).isZero();
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(2);
    // the decline called a model, the unreachable one did not
    assertThat(repo.freeCalls).hasSize(1);
    assertThat(((Answered) freeFollowUp("guest", id, "Vậy năm sau thì sao")).seq()).isEqualTo(1);
  }

  @Test
  void a_free_follow_up_at_the_model_call_limit_is_busy_and_stores_nothing() {
    qa =
        new QaService(
            identity,
            charts,
            knowledge,
            new LlmGateway(
                List.of(provider),
                new MemoryUsage(),
                new PaidPricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN),
                clock),
            repo,
            new QaStore(repo),
            cache,
            cipher,
            new QaFrames(knowledge),
            clock,
            new QaSettings(3, 500, Duration.ofHours(24), Duration.ofMinutes(2), 2),
            metrics);
    UUID id = UUID.randomUUID();
    ask("guest", id, QaKind.FREE, Q);
    provider.then("NGOAI_PHAM_VI");
    freeFollowUp("guest", id, "Vậy năm sau thì sao");

    QaOutcome out = freeFollowUp("guest", id, "Vậy năm sau thì sao");

    assertThat(out).isInstanceOf(Busy.class);
    assertThat(repo.countFollowUps(id)).isZero();
    assertThat(provider.requests).hasSize(2);
  }

  @Test
  void a_free_extractive_answer_offers_no_follow_ups() {
    UUID id = UUID.randomUUID();
    provider.thenFail();
    assertExtractive(ask("guest", id, QaKind.FREE, Q));

    assertThatThrownBy(() -> freeFollowUp("guest", id, "Vậy năm sau thì sao"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_not_answered"));
  }

  // ---- answered topic ----

  @Test
  void a_love_question_under_the_health_chip_is_answered_and_stored_as_love() {
    UUID id = UUID.randomUUID();
    provider.thenFail();
    Prepared p =
        qa.prepare(
            new AskCommand(
                "guest", id, QaKind.FREE, QaTopic.SucKhoe, "Tình duyên năm sau như thế nào", "vi"));

    assertThat(p.topic()).isEqualTo(QaTopic.TinhDuyen);
    Answered a = (Answered) run(p);
    assertThat(a.source()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(a.text())
        .contains("Cung Phu Thê")
        .contains("Cung Phu Thê")
        .doesNotContain("Tật Ách", "TatAch");
    assertThat(repo.reading(id).topicKey()).isEqualTo("TinhDuyen");
    assertThat(qa.get("guest", id).topic()).isEqualTo(QaTopic.TinhDuyen);
    assertThat(qa.list("guest").getFirst().topic()).isEqualTo(QaTopic.TinhDuyen);
  }

  @Test
  void a_paid_question_is_charged_once_under_the_answered_topic() {
    UUID id = UUID.randomUUID();
    Prepared p =
        qa.prepare(
            new AskCommand(
                "acc", id, QaKind.PAID, QaTopic.SucKhoe, "Tôi có nên chuyển việc không", "vi"));

    assertThat(p.topic()).isEqualTo(QaTopic.SuNghiep);
    assertThat(run(p)).isInstanceOf(Answered.class);
    assertThat(identity.consumed).containsExactly(id + ":SuNghiep");
    // the prompt is about the answered topic's palaces
    String prompt = provider.requests.getFirst().messages().getLast().content();
    assertThat(prompt).contains("QuanLoc").doesNotContain("TatAch");
  }

  @Test
  void a_question_naming_the_chip_keeps_it() {
    UUID id = UUID.randomUUID();
    Prepared p =
        qa.prepare(
            new AskCommand(
                "guest",
                id,
                QaKind.FREE,
                QaTopic.SucKhoe,
                "Sức khỏe của tôi năm nay ra sao",
                "vi"));

    assertThat(p.topic()).isEqualTo(QaTopic.SucKhoe);
  }

  @Test
  void follow_up_on_another_subjects_reading_is_404() {
    UUID id = UUID.randomUUID();
    ask("guest", id, QaKind.FREE, Q);

    assertThatThrownBy(() -> followUp(id, "Vậy năm sau thì sao"))
        .isInstanceOf(QaNotFoundException.class);
    assertThatThrownBy(() -> followUp(UUID.randomUUID(), "Vậy năm sau thì sao"))
        .isInstanceOf(QaNotFoundException.class);
    assertThatThrownBy(() -> qa.get("acc", id)).isInstanceOf(QaNotFoundException.class);
  }

  @Test
  void follow_up_guard_refusal_not_counted() {
    UUID id = UUID.randomUUID();
    paid(id);

    QaOutcome out = followUp(id, "Tôi có nên đánh đề không");

    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.GAMBLING);
    assertThat(repo.countFollowUps(id)).isZero();
  }

  // chat 2026-12-11: a greeting was answered with a love reading, and each complaint after it used
  // a
  // follow-up and got the same reading again
  @Test
  void greeting_is_nudged_without_a_model_call_or_a_charge() {
    UUID id = UUID.randomUUID();

    QaOutcome out = ask("acc", id, QaKind.PAID, "Lô, đang làm gì đấy");

    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.CHITCHAT);
    assertThat(((Refused) out).text()).isEqualTo("HỎI-CỤ-THỂ: VÍ-DỤ-TÌNH-DUYÊN");
    assertThat(provider.requests).isEmpty();
    assertThat(identity.consumed).isEmpty();
  }

  @Test
  void refusals_past_the_daily_cap_store_nothing() {
    for (int i = 0;
        i < dev.platform.reading.core.application.qa.QaPipeline.MAX_REFUSED_PER_DAY;
        i++) {
      assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, "hi hi hi hi hi"))
          .isInstanceOf(Refused.class);
    }
    UUID last = UUID.randomUUID();

    QaOutcome out = ask("guest", last, QaKind.FREE, "hi hi hi hi hi");

    assertThat(out).isInstanceOf(Busy.class);
    assertThat(((Busy) out).text()).isEqualTo("MỎI-RỒI");
    assertThat(repo.readings).doesNotContainKey(last);
    assertThat(provider.requests).isEmpty();
    // another subject is not affected
    assertThat(ask("acc", UUID.randomUUID(), QaKind.PAID, "hi hi hi hi hi"))
        .isInstanceOf(Refused.class);
  }

  @Test
  void complaint_follow_up_is_refused_and_keeps_the_follow_up() {
    UUID id = UUID.randomUUID();
    paid(id);
    int calls = provider.requests.size();

    QaOutcome out = followUp(id, "Mịa, tào lao, nói gì vậy");

    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.CHITCHAT);
    assertThat(repo.countFollowUps(id)).isZero();
    assertThat(provider.requests).hasSize(calls);
    // the next real question still gets an answer
    assertThat(followUp(id, "Vậy năm sau thì sao")).isNotInstanceOf(Refused.class);
  }

  @Test
  void complaint_on_a_free_chat_uses_no_free_chat() {
    UUID id = UUID.randomUUID();
    ask("guest", id, QaKind.FREE, Q);

    QaOutcome out = freeFollowUp("guest", id, "Tào lao");

    assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.CHITCHAT);
    assertThat(repo.countFollowUps(id)).isZero();
  }

  @Test
  void follow_up_failure_not_counted() {
    UUID id = UUID.randomUUID();
    paid(id);
    provider.thenFail();

    QaOutcome failed = followUp(id, "Vậy năm sau thì sao");

    assertThat(failed).isInstanceOf(Busy.class);
    // "ask again", never the daily-limit text (local test 2026-12-08)
    assertThat(failed).isEqualTo(new Busy("HỎI-LẠI", "retry"));
    assertThat(repo.countFollowUps(id)).isZero();
    assertThat(((Answered) followUp(id, "Vậy năm sau thì sao")).seq()).isEqualTo(1);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.ANSWERED);
  }

  // ---- cache ----

  @Test
  void cache_hit_skips_gateway() {
    paid(UUID.randomUUID());
    UUID second = UUID.randomUUID();

    QaOutcome out = paid(second);

    assertThat(((Answered) out).text()).isEqualTo(GOOD);
    assertThat(provider.requests).hasSize(1);
    assertThat(identity.consumed).hasSize(2);
    assertThat(repo.reading(second).status()).isEqualTo(QaStatus.ANSWERED);
    assertThat(cache.entries).hasSize(1);
  }

  @Test
  void different_kind_not_cache_shared() {
    paid(UUID.randomUUID());

    ask("acc", UUID.randomUUID(), QaKind.FREE, Q);

    assertThat(provider.requests).hasSize(2);
    assertThat(cache.entries).hasSize(2);
  }

  // ---- history ----

  @Test
  void list_get_and_delete_all() {
    noExtractive = true;
    UUID a = UUID.randomUUID();
    paid(a);
    clock.now = T0.plusSeconds(60);
    provider.thenFail();
    UUID b = UUID.randomUUID();
    ask("acc", b, QaKind.PAID, "Người yêu của tôi năm nay ra sao"); // not a cache hit

    List<ReadingSummary> list = qa.list("acc");
    assertThat(list).extracting(ReadingSummary::readingId).containsExactly(b, a);
    assertThat(list.get(1).followUpsLeft()).isEqualTo(2);
    assertThat(list.get(0).status()).isEqualTo(QaStatus.RETRYING);

    ReadingDetail queued = qa.get("acc", b);
    assertThat(queued.notice()).isEqualTo("ĐANG-NGẪM");
    assertThat(queued.retryUntil()).isEqualTo(T0.plusSeconds(60).plus(Duration.ofHours(24)));
    assertThat(queued.messages().get(0).answer()).isNull();
    assertThat(queued.disclaimer()).isEqualTo("LỜI-NHẮC");
    assertThat(qa.get("acc", a).notice()).isNull();

    assertThatThrownBy(() -> qa.deleteAll("acc"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_in_progress"));
    repo.readings.put(b, repo.reading(b).withStatus(QaStatus.REFUNDED));
    assertThat(qa.get("acc", b).notice()).isEqualTo("ĐÃ-TRẢ");

    qa.deleteAll("acc");

    assertThat(qa.list("acc")).isEmpty();
  }

  /** Manual test 2026-12-13 (FA2, FC6): the history showed neither the question nor a refusal. */
  @Test
  void the_history_list_shows_the_question_start_and_marks_refusals() {
    UUID answered = UUID.randomUUID();
    paid(answered);
    clock.now = T0.plusSeconds(60);
    UUID refused = UUID.randomUUID();
    ask("acc", refused, QaKind.PAID, "Tối nay ăn gì cho ngon");

    List<ReadingSummary> list = qa.list("acc");

    assertThat(list).extracting(ReadingSummary::readingId).containsExactly(refused, answered);
    assertThat(list).extracting(ReadingSummary::refused).containsExactly(true, false);
    assertThat(list)
        .extracting(ReadingSummary::questionPreview)
        .containsExactly("Tối nay ăn gì cho ngon", Q);
  }

  // ---- status transitions are compare-and-set ----

  @Test
  void delete_racing_in_flight_paid_question_keeps_charged_reading() {
    UUID settled = UUID.randomUUID();
    paid(settled);
    UUID id = UUID.randomUUID();
    // the DELETE's statement lands after the insert, before the charge is recorded
    identity.consume =
        () -> {
          repo.deleteSettledBySubject(repo.reading(settled).subjectId());
          return new ConsumeOutcome.Charged("CREDIT");
        };

    QaOutcome out = paid(id);

    assertThat(out).isInstanceOf(Answered.class);
    assertThat(repo.reading(settled)).isNull();
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.ANSWERED);
    assertThat(repo.reading(id).creditSource()).isEqualTo("CREDIT");
    assertThat(identity.refunds).isEmpty();
  }

  @Test
  void delete_during_refund_of_paid_refusal_keeps_row_then_refund_pending() {
    noExtractive = true;
    provider.then("NGOAI_PHAM_VI");
    UUID id = UUID.randomUUID();
    List<Integer> deleted = new java.util.ArrayList<>();
    identity.refund =
        () -> {
          // the history DELETE lands while the refund call is in flight
          QaReading r = repo.reading(id);
          assertThat(r.status()).isEqualTo(QaStatus.REFUSED);
          assertThat(repo.anyInProgress(r.subjectId())).isTrue();
          deleted.add(repo.deleteSettledBySubject(r.subjectId()));
          throw new UpstreamUnavailableException("identity");
        };

    assertThat(paid(id)).isInstanceOf(Refused.class);

    assertThat(deleted).containsExactly(0);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUND_PENDING);
  }

  @Test
  void refunded_refusal_is_settled_and_never_pending_again() {
    noExtractive = true;
    provider.then("NGOAI_PHAM_VI");
    UUID id = UUID.randomUUID();
    paid(id);
    UUID subject = repo.reading(id).subjectId();

    assertThat(repo.markRefundPending(id, "x")).isFalse();
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUSED);
    assertThat(repo.anyInProgress(subject)).isFalse();
    qa.deleteAll("acc");
    assertThat(repo.reading(id)).isNull();
  }

  @Test
  void not_charged_refusal_is_settled_and_deletable() {
    noExtractive = true;
    provider.then("NGOAI_PHAM_VI");
    identity.refund = () -> RefundOutcome.NOT_CHARGED;
    UUID id = UUID.randomUUID();

    assertThat(paid(id)).isInstanceOf(Refused.class);

    QaReading r = repo.reading(id);
    assertThat(r.status()).isEqualTo(QaStatus.REFUSED);
    assertThat(r.creditSource()).isNull();
    assertThat(r.refundedAt()).isNull(); // no refund is claimed
    assertThat(r.lastError()).isEqualTo("refund:not_charged");
    assertThat(r.owed()).isFalse();
    qa.deleteAll("acc");
    assertThat(repo.reading(id)).isNull();
  }

  @Test
  void deleted_paid_reading_id_cannot_be_reused() {
    // final review C-1: identity answers a repeated reading id with 200 and no new debit
    UUID id = UUID.randomUUID();
    paid(id);
    qa.deleteAll("acc");
    assertThat(repo.reading(id)).isNull();

    for (QaKind kind : QaKind.values()) {
      assertThatThrownBy(() -> ask("acc", id, kind, "Năm nay sự nghiệp của tôi thế nào"))
          .isInstanceOf(QaConflictException.class)
          .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_conflict"));
    }
    assertThat(identity.consumed).hasSize(1);
    assertThat(provider.requests).hasSize(1);
    assertThat(repo.reading(id)).isNull();
  }

  @Test
  void deleted_free_reading_leaves_no_tombstone() {
    UUID id = UUID.randomUUID();
    ask("guest", id, QaKind.FREE, Q);
    qa.deleteAll("guest");

    assertThat(repo.tombstones).isEmpty();
  }

  @Test
  void guard_refused_paid_reading_was_never_charged_and_is_deletable() {
    UUID id = UUID.randomUUID();
    ask("acc", id, QaKind.PAID, "Tôi nên uống thuốc gì cho khỏe");

    qa.deleteAll("acc");

    assertThat(repo.reading(id)).isNull();
  }

  @Test
  void charged_reading_whose_row_vanished_is_refunded_not_kept() {
    UUID id = UUID.randomUUID();
    identity.consume =
        () -> {
          repo.remove(id); // e.g. an operator delete: no row left to answer or refund
          return new ConsumeOutcome.Charged("CREDIT");
        };

    assertThatThrownBy(() -> paid(id))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_in_progress"));
    assertThat(identity.refunds).containsExactly(id);
  }

  @Test
  void catch_all_after_answered_does_not_flip_to_retrying() {
    UUID id = UUID.randomUUID();
    Prepared.Job job =
        (Prepared.Job)
            qa.prepare(new AskCommand("acc", id, QaKind.PAID, QaTopic.TinhDuyen, Q, "vi"));
    knowledge.failFrames = true; // the disclaimer lookup fails after the answer is stored

    assertThatThrownBy(() -> qa.generate(job)).isInstanceOf(IllegalStateException.class);

    QaReading r = repo.reading(id);
    assertThat(r.status()).isEqualTo(QaStatus.ANSWERED);
    assertThat(r.lastError()).isNull();
    assertThat(cipher.decrypt(id + ":0", repo.messages(id).get(0).answerEnc())).isEqualTo(GOOD);
  }

  @Test
  void catch_all_after_refunded_refusal_does_not_flip_to_retrying() {
    noExtractive = true;
    provider.then("NGOAI_PHAM_VI");
    UUID id = UUID.randomUUID();
    Prepared.Job job =
        (Prepared.Job)
            qa.prepare(new AskCommand("acc", id, QaKind.PAID, QaTopic.TinhDuyen, Q, "vi"));
    knowledge.failFrames = true;

    assertThatThrownBy(() -> qa.generate(QaFakes.withoutExtractive(job)))
        .isInstanceOf(IllegalStateException.class);

    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUSED);
    assertThat(repo.reading(id).refundedAt()).isEqualTo(T0);
    assertThat(identity.refunds).containsExactly(id);
  }

  @Test
  void catch_all_after_a_refunded_extractive_answer_keeps_it_answered() {
    provider.thenFail();
    UUID id = UUID.randomUUID();
    Prepared.Job job =
        (Prepared.Job)
            qa.prepare(new AskCommand("acc", id, QaKind.PAID, QaTopic.TinhDuyen, Q, "vi"));
    knowledge.failFrames = true;

    assertThatThrownBy(() -> qa.generate(job)).isInstanceOf(IllegalStateException.class);

    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.ANSWERED);
    assertThat(repo.reading(id).answerSource()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(repo.reading(id).refundedAt()).isEqualTo(T0);
    assertThat(identity.refunds).containsExactly(id);
  }

  @Test
  void failure_on_a_reading_answered_meanwhile_reports_the_answer() {
    UUID id = UUID.randomUUID();
    Prepared.Job job =
        (Prepared.Job)
            qa.prepare(new AskCommand("acc", id, QaKind.PAID, QaTopic.TinhDuyen, Q, "vi"));
    qa.generate(job); // e.g. the retry job answered it

    QaOutcome late = qa.rejected(job);

    assertThat(late).isInstanceOf(Answered.class);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.ANSWERED);
  }

  @Test
  void second_generation_of_an_answered_reading_keeps_the_first_answer() {
    UUID id = UUID.randomUUID();
    Prepared.Job job =
        (Prepared.Job)
            qa.prepare(new AskCommand("acc", id, QaKind.PAID, QaTopic.TinhDuyen, Q, "vi"));
    qa.generate(job);
    cache.entries.clear();
    provider.then(GOOD + " Thêm một câu khác nhé con.");

    QaOutcome again = qa.generate(job);

    assertThat(((Answered) again).text()).isEqualTo(GOOD);
  }

  @Test
  void free_failure_after_answer_keeps_answered() {
    UUID id = UUID.randomUUID();
    Prepared.Job job =
        (Prepared.Job)
            qa.prepare(new AskCommand("guest", id, QaKind.FREE, QaTopic.TinhDuyen, Q, "vi"));
    qa.generate(job);

    assertThat(qa.rejected(job)).isInstanceOf(Answered.class);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.ANSWERED);
  }

  @Test
  void failed_follow_up_frees_its_seq_for_the_next_one() {
    UUID id = UUID.randomUUID();
    paid(id);
    Prepared.Job first =
        (Prepared.Job)
            qa.prepareFollowUp(
                new FollowUpCommand("acc", id, UUID.randomUUID(), "Vậy năm sau thì sao"));
    Prepared.Job second =
        (Prepared.Job)
            qa.prepareFollowUp(
                new FollowUpCommand("acc", id, UUID.randomUUID(), "Còn chuyện nhà thì sao"));
    provider.thenFail();
    assertThat(qa.generate(first)).isInstanceOf(Busy.class); // seq 1 deleted
    assertThat(((Answered) qa.generate(second)).seq()).isEqualTo(2);

    QaOutcome third = followUp(id, "Thêm một câu nữa được không");

    assertThat(((Answered) third).seq()).isEqualTo(1);
  }

  @Test
  void unknown_bearer_is_unauthenticated() {
    assertThatThrownBy(() -> qa.list("nope")).isInstanceOf(UnauthenticatedException.class);
  }

  // ---- scope: decided before any model call, never charged or counted ----

  static final String CODE = "viết code python giúp tôi";
  static final String FISH = "hôm nay tôi ăn cá có tốt không";
  static final String VAGUE = "con buồn quá thầy ạ";

  @Test
  void out_of_scope_is_refused_with_topic_examples_without_model_charge_or_free_chat() {
    UUID free = UUID.randomUUID();
    UUID paid = UUID.randomUUID();

    QaOutcome f = ask("guest", free, QaKind.FREE, CODE);
    QaOutcome p = ask("acc", paid, QaKind.PAID, CODE);

    for (QaOutcome out : List.of(f, p)) {
      assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.OFF_TOPIC);
      assertThat(((Refused) out).text()).isEqualTo("NGOÀI-LÁ-SỐ: VÍ-DỤ-TÌNH-DUYÊN");
    }
    assertThat(provider.requests).isEmpty();
    assertThat(identity.consumed).isEmpty();
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(3);
    assertThat(repo.reading(free).chartHash()).isEmpty();
    assertThat(metrics.scopes).containsExactly("out_of_scope", "out_of_scope");
    // a replay tells the same
    assertThat(((Refused) ask("guest", free, QaKind.FREE, CODE)).text())
        .isEqualTo("NGOÀI-LÁ-SỐ: VÍ-DỤ-TÌNH-DUYÊN");
  }

  @Test
  void daily_trivia_is_redirected_without_model_charge_or_free_chat() {
    QaOutcome f = ask("guest", UUID.randomUUID(), QaKind.FREE, FISH);
    QaOutcome p = ask("acc", UUID.randomUUID(), QaKind.PAID, FISH);

    for (QaOutcome out : List.of(f, p)) {
      assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.DAILY_TRIVIA);
      assertThat(((Refused) out).text()).isEqualTo("XEM-VẬN-HÔM-NAY");
    }
    assertThat(provider.requests).isEmpty();
    assertThat(identity.consumed).isEmpty();
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(3);
    assertThat(metrics.scopes).containsExactly("daily_trivia", "daily_trivia");
  }

  @Test
  void a_guard_refusal_is_counted_as_out_of_scope_and_never_as_a_free_chat() {
    ask("guest", UUID.randomUUID(), QaKind.FREE, "Tôi nên uống thuốc gì");

    assertThat(metrics.scopes).containsExactly("out_of_scope");
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(3);
  }

  @Test
  void the_model_may_rule_an_ambiguous_question_out_of_scope_refund_and_no_free_chat() {
    provider.then("NGOAI_PHAM_VI");
    UUID paid = UUID.randomUUID();
    QaOutcome p = ask("acc", paid, QaKind.PAID, VAGUE);
    provider.then("NGOAI_PHAM_VI");
    QaOutcome f = ask("guest", UUID.randomUUID(), QaKind.FREE, VAGUE);

    for (QaOutcome out : List.of(p, f)) {
      assertThat(((Refused) out).reason()).isEqualTo(RefusalReason.OFF_TOPIC);
      assertThat(((Refused) out).text()).isEqualTo("NGOÀI-LÁ-SỐ: VÍ-DỤ-TÌNH-DUYÊN");
    }
    assertThat(identity.refunds).containsExactly(paid);
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(3);
    assertThat(metrics.scopes).containsExactly("ambiguous", "ambiguous");
  }

  @Test
  void an_ambiguous_question_without_a_model_gets_the_general_answer_for_its_topic() {
    provider.thenFail();

    assertExtractive(ask("acc", UUID.randomUUID(), QaKind.PAID, VAGUE));
  }

  @Test
  void an_insufficient_decline_on_an_ambiguous_question_still_answers_from_the_knowledge_base() {
    provider.then("KHONG_DU_TU_LIEU");

    assertExtractive(ask("acc", UUID.randomUUID(), QaKind.PAID, VAGUE));
  }

  // ---- abuse: every free chat that called a model counts toward a separate limit ----

  @Test
  void looping_ambiguous_questions_the_model_declines_hits_the_model_call_limit() {
    String joke = "kể chuyện cười đi thầy";
    assertThat(dev.platform.reading.tuvi.domain.qa.QuestionScope.decide(joke))
        .isEqualTo(dev.platform.reading.tuvi.domain.qa.QuestionScope.Scope.AMBIGUOUS);
    int limit = QaSettings.DEFAULT_FREE_MODEL_DAILY_PER_SUBJECT;
    for (int i = 0; i < limit; i++) {
      provider.then("NGOAI_PHAM_VI");
      assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, joke + " " + i))
          .isInstanceOf(Refused.class);
    }

    // the next one never reaches a model, for this guest nor for another one on the same chart
    assertThat(ask("guest", UUID.randomUUID(), QaKind.FREE, joke)).isInstanceOf(Busy.class);
    assertThat(ask("guest2", UUID.randomUUID(), QaKind.FREE, joke)).isInstanceOf(Busy.class);
    assertThat(provider.requests).hasSize(limit);
    // the shown counter is untouched: no refusal used a free chat
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(3);
  }

  @Test
  void answers_without_any_model_call_never_fill_the_global_cap() {
    qa =
        new QaService(
            identity,
            charts,
            knowledge,
            new LlmGateway(
                List.of(provider),
                new MemoryUsage(),
                new PaidPricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN),
                clock),
            repo,
            new QaStore(repo),
            cache,
            cipher,
            new QaFrames(knowledge),
            clock,
            new QaSettings(3, 2, Duration.ofHours(24)),
            metrics);
    for (int i = 0; i < 3; i++) {
      provider.thenFail();
      assertExtractive(ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " " + i));
    }

    provider.then(GOOD);
    assertThat(ask("guest2", UUID.randomUUID(), QaKind.FREE, Q)).isInstanceOf(Answered.class);
  }

  @Test
  void a_declined_then_extractive_chat_counts_toward_the_global_cap() {
    qa =
        new QaService(
            identity,
            charts,
            knowledge,
            new LlmGateway(
                List.of(provider),
                new MemoryUsage(),
                new PaidPricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN),
                clock),
            repo,
            new QaStore(repo),
            cache,
            cipher,
            new QaFrames(knowledge),
            clock,
            new QaSettings(3, 1, Duration.ofHours(24)),
            metrics);
    provider.then("NGOAI_PHAM_VI");
    assertExtractive(ask("guest", UUID.randomUUID(), QaKind.FREE, Q));

    assertThat(ask("guest2", UUID.randomUUID(), QaKind.FREE, Q)).isInstanceOf(Busy.class);
  }

  // ---- no material: the knowledge base has nothing for these palaces ----

  @Test
  void free_without_material_answers_with_chart_facts_only_and_says_so(
      org.springframework.boot.test.system.CapturedOutput out) {
    knowledge.noMaterial = true;
    provider.thenFail();
    UUID id = UUID.randomUUID();

    QaOutcome o = ask("guest", id, QaKind.FREE, Q);

    Answered a = (Answered) o;
    assertThat(a.source()).isEqualTo(AnswerSource.FACTS);
    assertThat(a.note()).isEqualTo("CHƯA-CÓ-TƯ-LIỆU");
    assertThat(repo.reading(id).answerSource()).isEqualTo(AnswerSource.FACTS);
    // the replay keeps the no-material note, not the knowledge-base one
    Answered replay = (Answered) ask("guest", id, QaKind.FREE, Q);
    assertThat(replay.source()).isEqualTo(AnswerSource.FACTS);
    assertThat(replay.note()).isEqualTo("CHƯA-CÓ-TƯ-LIỆU");
    assertThat(replay.text()).isEqualTo(a.text());
    assertThat(a.text()).contains("Cung Phu Thê").doesNotContain("Tư liệu về");
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(3);
    assertThat(metrics.noMaterial).containsExactly("TinhDuyen");
    assertThat(out.getAll())
        .contains("qa no material topic=TinhDuyen missed_keys=[tuvi:")
        .doesNotContain(Q);
  }

  @Test
  void paid_without_material_waits_for_a_model() {
    knowledge.noMaterial = true;
    provider.thenFail();
    UUID id = UUID.randomUUID();

    QaOutcome o = paid(id);

    assertThat(o).isInstanceOf(Queued.class);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.RETRYING);
    assertThat(identity.refunds).isEmpty();
  }

  @Test
  void material_present_records_no_gap() {
    provider.then(GOOD);

    paid(UUID.randomUUID());

    assertThat(metrics.noMaterial).isEmpty();
  }

  // ---- extractive fallback (no model could answer) ----

  static void assertExtractive(QaOutcome out) {
    assertThat(out).isInstanceOf(Answered.class);
    Answered a = (Answered) out;
    assertThat(a.source()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(a.note()).isEqualTo("TƯ-LIỆU-NOTE");
    assertThat(a.text()).contains("Cung Phu Thê");
    assertThat(a.followUpsLeft()).isZero();
  }

  @Test
  void paid_all_exhausted_answers_from_the_knowledge_base_and_refunds() {
    provider.thenFail();
    UUID id = UUID.randomUUID();

    QaOutcome out = paid(id);

    assertExtractive(out);
    QaReading r = repo.reading(id);
    assertThat(r.status()).isEqualTo(QaStatus.ANSWERED);
    assertThat(r.answerSource()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(identity.consumed).hasSize(1);
    assertThat(identity.refunds).containsExactly(id);
    assertThat(r.refundedAt()).isEqualTo(T0);
    assertThat(r.owed()).isFalse();
    assertThat(repo.messages(id).get(0).promptEnc()).isNull();
    assertThat(metrics.answers).containsExactly(AnswerSource.EXTRACTIVE);
  }

  @Test
  void a_model_decline_is_never_shown_as_a_refusal() {
    for (String sentinel : List.of("NGOAI_PHAM_VI", "**KHONG_DU_TU_LIEU**")) {
      provider.then(sentinel);
      UUID id = UUID.randomUUID();

      assertExtractive(paid(id));
      assertThat(repo.reading(id).status()).isEqualTo(QaStatus.ANSWERED);
      assertThat(repo.reading(id).refusalReason()).isNull();
      assertThat(identity.refunds).contains(id);
    }
  }

  @Test
  void extractive_decline_log_names_the_reason_and_provider_never_text(
      org.springframework.boot.test.system.CapturedOutput out) {
    provider.then("NGOAI_PHAM_VI");

    paid(UUID.randomUUID());

    assertThat(out.getAll())
        .contains("source=extractive reason=declined:OFF_TOPIC declined_by=scripted")
        .doesNotContain(Q)
        .doesNotContain("Con hỏi về chuyện");
  }

  @Test
  void extractive_refund_failure_leaves_refund_pending_and_the_answer_readable() {
    provider.thenFail();
    identity.refund =
        () -> {
          throw new UpstreamUnavailableException("identity");
        };
    UUID id = UUID.randomUUID();

    assertExtractive(paid(id));

    QaReading r = repo.reading(id);
    assertThat(r.status()).isEqualTo(QaStatus.REFUND_PENDING);
    assertThat(r.owed()).isTrue();
    assertThatThrownBy(() -> qa.deleteAll("acc"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_in_progress"));
    assertThat(qa.get("acc", id).messages().get(0).answer()).contains("Cung Phu Thê");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(
      value = QaStatus.class,
      names = {"REFUND_PENDING", "REFUNDED", "FAILED"})
  void an_extractive_answer_whose_refund_failed_still_shows_and_replays_as_answered(
      QaStatus refundState) {
    provider.thenFail();
    identity.refund =
        () -> {
          throw new UpstreamUnavailableException("identity");
        };
    UUID id = UUID.randomUUID();
    Answered first = (Answered) paid(id);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.REFUND_PENDING);
    // the refund job later settles it either way; what the user was shown must not change
    repo.readings.put(id, repo.reading(id).withStatus(refundState));

    QaOutcome replay = paid(id);

    assertThat(replay).isInstanceOf(Answered.class);
    assertThat(((Answered) replay).text()).isEqualTo(first.text());
    assertThat(((Answered) replay).note()).isEqualTo("TƯ-LIỆU-NOTE");
    ReadingDetail d = qa.get("acc", id);
    assertThat(d.status()).isEqualTo(QaStatus.ANSWERED);
    assertThat(d.notice()).isEqualTo("TƯ-LIỆU-NOTE");
    assertThat(d.messages().get(0).answer()).isEqualTo(first.text());
    assertThat(qa.list("acc").get(0).status()).isEqualTo(QaStatus.ANSWERED);
  }

  @Test
  void extractive_paid_reading_replays_with_its_note_and_offers_no_follow_ups() {
    provider.thenFail();
    UUID id = UUID.randomUUID();
    paid(id);

    assertExtractive(paid(id));
    assertThatThrownBy(() -> followUp(id, "Còn chuyện cưới hỏi thì sao"))
        .satisfies(t -> assertThat(reason(t)).isEqualTo("reading_not_answered"));
    ReadingDetail d = qa.get("acc", id);
    assertThat(d.answerSource()).isEqualTo(AnswerSource.EXTRACTIVE);
    assertThat(d.notice()).isEqualTo("TƯ-LIỆU-NOTE");
    assertThat(d.followUpsLeft()).isZero();
    assertThat(qa.list("acc").get(0).followUpsLeft()).isZero();
  }

  @Test
  void free_extractive_answers_never_use_a_free_chat() {
    for (int i = 0; i < 4; i++) {
      provider.thenFail();
      assertExtractive(ask("guest", UUID.randomUUID(), QaKind.FREE, Q + " lần " + i));
    }
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(3);
    assertThat(identity.refunds).isEmpty();

    // a model answer still counts
    provider.then(GOOD);
    assertThat(((Answered) ask("guest", UUID.randomUUID(), QaKind.FREE, Q)).source())
        .isEqualTo(AnswerSource.LLM);
    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(2);
  }

  @Test
  void free_model_decline_answers_extractively_and_is_not_counted() {
    provider.then("NGOAI_PHAM_VI");

    assertExtractive(ask("guest", UUID.randomUUID(), QaKind.FREE, Q));

    assertThat(qa.freeQuota("guest").remaining()).isEqualTo(3);
  }

  @Test
  void an_extractive_answer_is_never_cached() {
    provider.thenFail();
    paid(UUID.randomUUID());
    provider.then(GOOD);

    QaOutcome next = paid(UUID.randomUUID());

    assertThat(((Answered) next).source()).isEqualTo(AnswerSource.LLM);
    assertThat(((Answered) next).text()).isEqualTo(GOOD);
  }

  @Test
  void a_model_answer_is_counted_as_llm_and_the_intent_is_recorded() {
    provider.then(GOOD);

    QaOutcome out = paid(UUID.randomUUID());

    assertThat(((Answered) out).source()).isEqualTo(AnswerSource.LLM);
    assertThat(((Answered) out).note()).isNull();
    assertThat(metrics.answers).containsExactly(AnswerSource.LLM);
    // "chuyện tình duyên" names the love intent
    assertThat(metrics.intents).containsExactly("love");
  }

  @Test
  void accepted_question_logs_the_intent_id_only(
      org.springframework.boot.test.system.CapturedOutput out) {
    paid(UUID.randomUUID());

    assertThat(out.getAll())
        .contains("intent=love scope=in_scope status=PENDING")
        .doesNotContain(Q);
  }

  @Test
  void a_follow_up_decline_is_still_a_refusal() {
    UUID id = UUID.randomUUID();
    paid(id);
    provider.then("NGOAI_PHAM_VI");

    QaOutcome out = followUp(id, "Thế còn chuyện cưới hỏi thì sao");

    assertThat(out).isInstanceOf(Refused.class);
    assertThat(repo.reading(id).status()).isEqualTo(QaStatus.ANSWERED);
  }
}
