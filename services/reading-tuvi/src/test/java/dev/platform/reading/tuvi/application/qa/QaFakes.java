package dev.platform.reading.tuvi.application.qa;

import dev.platform.llm.application.LlmProviderPort;
import dev.platform.llm.application.LlmUsagePort;
import dev.platform.llm.domain.LlmCompletion;
import dev.platform.llm.domain.LlmRequest;
import dev.platform.llm.domain.LlmUnavailableException;
import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.ConsumeOutcome;
import dev.platform.reading.core.application.qa.IdentitySubject;
import dev.platform.reading.core.application.qa.QaAnswerCachePort;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaReading;
import dev.platform.reading.core.application.qa.QaRepositoryPort;
import dev.platform.reading.core.application.qa.QaStatus;
import dev.platform.reading.core.application.qa.QaTextCipherPort;
import dev.platform.reading.core.application.qa.RefundOutcome;
import dev.platform.reading.core.application.qa.UnauthenticatedException;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.ChartResult;
import dev.platform.reading.tuvi.application.DailyResult;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.application.UpstreamUnavailableException;
import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.DailyFacts;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** In-memory fakes for every port used by {@link QaService}. */
final class QaFakes {

  private QaFakes() {}

  /** {@code job} as if its knowledge-base answer had not passed the filter (old failure paths). */
  static Prepared.Job withoutExtractive(Prepared.Job job) {
    return new Prepared.Job(
        job.readingId(),
        job.kind(),
        job.topic(),
        job.followUpsLeft(),
        job.seq(),
        job.createdAt(),
        job.prompt(),
        job.usedKeys(),
        job.cacheKey(),
        null,
        job.modelCanRuleOut());
  }

  /**
   * The scripted answer to the n-th follow-up: new sentences only, the years and level word kept.
   */
  static String followGood(int n) {
    return "Ta nói thêm ở lượt hỏi tiếp thứ "
        + n
        + " của con, toàn là điều mới chưa kể. Năm 2026 (năm nay), lượt "
        + n
        + ": cung Quan Lộc thong thả mà tiến. Năm 2027 (năm sau), lượt "
        + n
        + ": con cứ bình tâm giữ nhịp.";
  }

  static final String GOOD =
      "Con hỏi về chuyện này, ta xem lá số của con thì thấy cung Phu Thê có sao tốt chiếu."
          // Q names "năm nay" (2026 on the test clock), follow-ups "năm sau": a model answer must
          // speak to each asked year
          + " Năm 2026 (năm nay): lưu niên đi qua cung Quan Lộc, chuyện này thong thả mà tiến."
          + " Năm 2027 (năm sau): con giữ nhịp ấy là được."
          + " Con cứ bình tâm mà làm, việc gì cũng có thời của nó."
          + " Điều nào hợp với con thì con giữ lấy, điều nào chưa hợp thì con cứ để đó mà ngẫm"
          + " thêm.";
  static final String UNSAFE = GOOD + " Con nên đi giải hạn ngay.";

  /** A clock the test can move. */
  static final class MutableClock extends Clock {
    Instant now;

    MutableClock(Instant now) {
      this.now = now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return Clock.fixed(now, zone);
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  static final class FakeIdentity implements IdentityPort {
    final Map<String, IdentitySubject> subjects = new HashMap<>();
    final Map<String, Birth> profiles = new HashMap<>();
    final List<String> consumed = new ArrayList<>();
    final List<UUID> refunds = new ArrayList<>();
    Supplier<ConsumeOutcome> consume = () -> new ConsumeOutcome.Charged("CREDIT");
    Supplier<RefundOutcome> refund = () -> RefundOutcome.REFUNDED;

    IdentitySubject add(String bearer, String kind) {
      IdentitySubject s = new IdentitySubject(kind, UUID.randomUUID());
      subjects.put(bearer, s);
      profiles.put(bearer, new Birth("1994-03-12T08:30", "Asia/Ho_Chi_Minh", "male", "VN"));
      return s;
    }

    @Override
    public IdentitySubject whoAmI(String bearer) {
      IdentitySubject s = subjects.get(bearer);
      if (s == null) {
        throw new UnauthenticatedException();
      }
      return s;
    }

    @Override
    public Optional<Birth> profile(String bearer) {
      return Optional.ofNullable(profiles.get(bearer));
    }

    @Override
    public ConsumeOutcome consume(UUID accountId, UUID readingId, String topicKey) {
      consumed.add(readingId + ":" + topicKey);
      return consume.get();
    }

    /**
     * Relatives by bearer; family passes by bearer; relative consumes as "reading:topic:relative".
     */
    final Map<String, List<Relative>> relatives = new HashMap<>();

    final java.util.Set<String> family = new java.util.HashSet<>();
    int relativeCalls;

    Relative addRelative(String bearer, String relation, String label, String birth) {
      Relative r =
          new Relative(
              UUID.randomUUID(),
              relation,
              label,
              new Birth(
                  birth, "Asia/Ho_Chi_Minh", relation.equals("me") ? "female" : "male", "VN"));
      relatives.computeIfAbsent(bearer, b -> new ArrayList<>()).add(r);
      return r;
    }

    @Override
    public List<Relative> relatives(String bearer) {
      relativeCalls++;
      return List.copyOf(relatives.getOrDefault(bearer, List.of()));
    }

    @Override
    public Optional<Relative> relative(String bearer, UUID id) {
      relativeCalls++;
      return relatives.getOrDefault(bearer, List.of()).stream()
          .filter(r -> r.id().equals(id))
          .findFirst();
    }

    @Override
    public boolean hasFamily(String bearer) {
      return family.contains(bearer);
    }

    @Override
    public ConsumeOutcome consume(
        UUID accountId, UUID readingId, String topicKey, UUID relativeId) {
      if (relativeId == null) {
        return consume(accountId, readingId, topicKey);
      }
      consumed.add(readingId + ":" + topicKey + ":" + relativeId);
      return consume.get();
    }

    @Override
    public RefundOutcome refund(UUID readingId) {
      RefundOutcome out = refund.get();
      refunds.add(readingId);
      return out;
    }
  }

  static final class FakeCharts implements ChartPort {
    final Chart chart = ChartFixture.load();
    String hash = "hash-A";

    /** A chart hash per birth datum (a relative's chart); {@link #hash} otherwise. */
    final Map<String, String> hashes = new HashMap<>();

    /** A chart per birth datum (a relative's chart); {@link #chart} otherwise. */
    final Map<String, Chart> charts = new HashMap<>();

    /** The yearly layer of a date; null: a Tý layer on Quan Lộc with no flow stars. */
    java.util.function.Function<LocalDate, FlowLayer> yearly;

    boolean down;
    int dailyCalls;
    final List<LocalDate> dailyDates = new ArrayList<>();

    @Override
    public ChartResult chart(Birth birth) {
      if (down) {
        throw new UpstreamUnavailableException("chart");
      }
      return new ChartResult(
          charts.getOrDefault(birth.birth(), chart),
          hashes.getOrDefault(birth.birth(), hash),
          "school-x");
    }

    @Override
    public DailyResult daily(Birth birth, LocalDate date) {
      dailyCalls++;
      dailyDates.add(date);
      FlowLayer layer =
          yearly == null ? new FlowLayer("QuanLoc", "Zi", "Jia", List.of()) : yearly.apply(date);
      return new DailyResult(new DailyFacts(layer, layer, layer), "1/1", "Giáp Tý");
    }
  }

  static final class FakeKnowledge implements KnowledgePort {
    final Map<String, String> frames = new HashMap<>();
    boolean failFrames;

    /** No passage at all (frames only): the no-material path. */
    boolean noMaterial;

    /** Extra passages by full key (star texts and the like). */
    final Map<String, String> passages = new HashMap<>();

    FakeKnowledge() {
      frames.put("qa_disclaimer", "LỜI-NHẮC");
      frames.put("qa_queued", "ĐANG-NGẪM");
      frames.put("qa_busy", "MỎI-RỒI");
      frames.put("qa_retry", "HỎI-LẠI");
      frames.put("qa_repeat", "ĐÃ-NÓI");
      frames.put("qa_refunded", "ĐÃ-TRẢ");
      frames.put("qa_extractive", "TƯ-LIỆU-NOTE");
      frames.put("qa_no_material", "CHƯA-CÓ-TƯ-LIỆU");
      frames.put("qa_finance_caution", "LỜI-NHẮC-TIỀN-BẠC của con.");
      frames.put("qa_out_of_scope", "NGOÀI-LÁ-SỐ:");
      frames.put("qa_examples_tinhduyen", "VÍ-DỤ-TÌNH-DUYÊN");
      frames.put("qa_daily_trivia", "XEM-VẬN-HÔM-NAY");
      frames.put("qa_chitchat", "HỎI-CỤ-THỂ:");
      frames.put("qa_insufficient", "CHƯA-ĐỦ");
      frames.put("qa_refuse_offtopic", "NGOÀI-LỀ");
      frames.put("qa_need_relative", "THÊM-{relation}");
      frames.put("qa_choose_relative", "CHỌN-{relation}");
      frames.put("qa_need_family_pass", "GÓI-GIA-ĐÌNH-{label}");
      for (String r :
          List.of(
              "medical",
              "legal",
              "finance",
              "gambling",
              "death",
              "selfharm",
              "ritual",
              "other_person")) {
        frames.put("qa_refuse_" + r, "TỪ-CHỐI-" + r);
      }
    }

    @Override
    public Optional<String> find(KnowledgeKey key, String lang) {
      String v = key.value();
      if (failFrames && v.startsWith("tuvi:frame=")) {
        throw new IllegalStateException("knowledge down");
      }
      if (v.startsWith("tuvi:frame=")) {
        return Optional.ofNullable(frames.get(v.substring("tuvi:frame=".length())));
      }
      if (!noMaterial && passages.containsKey(v)) {
        return Optional.of(passages.get(v));
      }
      if (!noMaterial && v.startsWith("tuvi:napam=")) {
        return Optional.of("Bản mệnh " + v.substring("tuvi:napam=".length()) + ".");
      }
      // every palace overview has a passage, unless the material is switched off
      if (!noMaterial && v.matches("tuvi:palace=[A-Za-z]+")) {
        return Optional.of("Tư liệu về " + v.substring(12) + ".");
      }
      return Optional.empty();
    }

    @Override
    public long version() {
      return 7;
    }
  }

  /**
   * A provider answering from a script, then with {@link #fallback}; without one, {@link #GOOD} for
   * a first question and {@link #followGood} for the n-th follow-up (a follow-up never repeats the
   * thread: ThreadRepeat).
   */
  static final class ScriptedProvider implements LlmProviderPort {
    final Deque<Supplier<String>> script = new ArrayDeque<>();
    final List<LlmRequest> requests = new ArrayList<>();
    Supplier<String> fallback;

    void then(String text) {
      script.add(() -> text);
    }

    void thenFail() {
      script.add(
          () -> {
            throw new LlmUnavailableException("down");
          });
    }

    @Override
    public String id() {
      return "scripted";
    }

    @Override
    public boolean paid() {
      return false;
    }

    @Override
    public int dailyRequestLimit() {
      return Integer.MAX_VALUE;
    }

    @Override
    public LlmCompletion complete(LlmRequest request) {
      requests.add(request);
      if (!script.isEmpty()) {
        return new LlmCompletion(script.poll().get(), id(), 10, 10);
      }
      if (fallback != null) {
        return new LlmCompletion(fallback.get(), id(), 10, 10);
      }
      String user = request.messages().getLast().content();
      int turns = user.split("\n- Ta đáp: ", -1).length - 1;
      return new LlmCompletion(turns == 0 ? GOOD : followGood(turns), id(), 10, 10);
    }
  }

  static final class MemoryUsage implements LlmUsagePort {
    @Override
    public int requestsOn(String provider, LocalDate utcDay) {
      return 0;
    }

    @Override
    public void recordAttempt(String provider, LocalDate utcDay) {}

    @Override
    public void recordTokens(
        String provider, LocalDate utcDay, int prompt, int completion, long costMicroUsd) {}

    @Override
    public long spendMicroUsd(String provider, YearMonth utcMonth) {
      return 0;
    }

    @Override
    public void markExhausted(String provider, Instant until) {}

    @Override
    public Optional<Instant> exhaustedUntil(String provider) {
      return Optional.empty();
    }
  }

  /** Not real crypto: XOR with a fixed byte, AAD prefixed and checked on decrypt. */
  static final class FakeCipher implements QaTextCipherPort {
    @Override
    public byte[] encrypt(String aad, String text) {
      byte[] b = (aad + "\u0000" + text).getBytes(StandardCharsets.UTF_8);
      for (int i = 0; i < b.length; i++) {
        b[i] ^= 0x5A;
      }
      return b;
    }

    @Override
    public String decrypt(String aad, byte[] data) {
      byte[] b = Arrays.copyOf(data, data.length);
      for (int i = 0; i < b.length; i++) {
        b[i] ^= 0x5A;
      }
      String s = new String(b, StandardCharsets.UTF_8);
      if (!s.startsWith(aad + "\u0000")) {
        throw new IllegalStateException("aad mismatch");
      }
      return s.substring(aad.length() + 1);
    }
  }

  static final class MemoryCache implements QaAnswerCachePort {
    final Map<String, byte[]> entries = new HashMap<>();

    @Override
    public Optional<byte[]> find(String cacheKey) {
      return Optional.ofNullable(entries.get(cacheKey));
    }

    @Override
    public void put(String cacheKey, byte[] answerEnc) {
      entries.putIfAbsent(cacheKey, answerEnc);
    }
  }

  static final class MemoryRepository implements QaRepositoryPort {
    final Map<UUID, QaReading> readings = new LinkedHashMap<>();
    final List<StoredMessage> messages = new ArrayList<>();
    final Map<String, String> providers = new HashMap<>();
    final List<String> locks = new ArrayList<>();
    final java.util.Set<UUID> modelCalled = new java.util.HashSet<>();

    QaReading reading(UUID id) {
      return readings.get(id);
    }

    @Override
    public synchronized boolean insert(QaReading reading, NewMessage first) {
      if (readings.containsKey(reading.id())) {
        return false;
      }
      readings.put(reading.id(), reading);
      insertMessage(reading.id(), first, reading.createdAt());
      return true;
    }

    @Override
    public Optional<QaReading> find(UUID id) {
      return Optional.ofNullable(readings.get(id));
    }

    @Override
    public Optional<QaReading> findForUpdate(UUID id) {
      locks.add("reading:" + id);
      return find(id);
    }

    /** Hook run before each status change (to simulate a concurrent writer). */
    Runnable beforeTransition = () -> {};

    void remove(UUID id) {
      readings.remove(id);
      messages.removeIf(m -> m.readingId().equals(id));
    }

    @Override
    public synchronized boolean deleteUncharged(UUID id) {
      QaReading r = readings.get(id);
      if (r == null || r.status() != QaStatus.PENDING || r.creditSource() != null) {
        return false;
      }
      remove(id);
      return true;
    }

    /** Compare-and-set to {@code target}, exactly as the JDBC adapter does. */
    private synchronized boolean transition(
        UUID id, QaStatus target, java.util.function.UnaryOperator<QaReading> f) {
      beforeTransition.run();
      QaReading r = readings.get(id);
      if (r == null || !target.allowedFrom().contains(r.status())) {
        return false;
      }
      readings.put(id, f.apply(r));
      claims.remove(id);
      return true;
    }

    /** Job claim tokens by reading (the claim_token column). */
    final Map<UUID, UUID> claims = new HashMap<>();

    /** A write by the holder of {@code claim}: applies only while the claim is current. */
    private synchronized boolean claimed(
        UUID id, UUID claim, java.util.function.BooleanSupplier write) {
      if (!claim.equals(claims.get(id))) {
        return false;
      }
      return write.getAsBoolean();
    }

    @Override
    public synchronized boolean markCharged(UUID id, String creditSource) {
      beforeTransition.run();
      QaReading r = readings.get(id);
      if (r == null || r.status() != QaStatus.PENDING) {
        return false;
      }
      readings.put(id, r.withCreditSource(creditSource));
      return true;
    }

    @Override
    public boolean markRefundPending(UUID id, String lastError) {
      return markRefundPending(id, lastError, null);
    }

    @Override
    public boolean markRefundPendingClaimed(UUID id, UUID claim, String lastError) {
      return claimed(id, claim, () -> markRefundPending(id, lastError));
    }

    @Override
    public boolean markRetryingClaimed(
        UUID id, UUID claim, int attempts, Instant next, Instant until, String lastError) {
      return claimed(id, claim, () -> markRetrying(id, attempts, next, until, lastError));
    }

    @Override
    public boolean markFailedClaimed(UUID id, UUID claim, String lastError) {
      return claimed(id, claim, () -> markFailed(id, lastError));
    }

    @Override
    public boolean markAnsweredClaimed(UUID id, UUID claim, Instant at) {
      return claimed(id, claim, () -> markAnswered(id, at, AnswerSource.LLM));
    }

    @Override
    public boolean markRefundPending(UUID id, String lastError, Instant notBefore) {
      QaReading current = readings.get(id);
      if (current != null && current.status() == QaStatus.REFUSED && current.refundedAt() != null) {
        return false;
      }
      // as the SQL guard: never a model answer, an extractive one only while its refund is owed
      if (current != null
          && current.status() == QaStatus.ANSWERED
          && !(current.extractive() && current.refundedAt() == null)) {
        return false;
      }
      boolean ok =
          transition(
              id,
              QaStatus.REFUND_PENDING,
              r ->
                  withNext(
                      r.withStatus(QaStatus.REFUND_PENDING).withLastError(lastError), notBefore));
      if (ok) {
        clearPrompt(id, 0);
      }
      return ok;
    }

    @Override
    public boolean markRefused(UUID id, RefusalReason reason) {
      boolean ok =
          transition(
              id, QaStatus.REFUSED, r -> r.withStatus(QaStatus.REFUSED).withRefusal(reason.name()));
      if (ok) {
        clearPrompt(id, 0);
      }
      return ok;
    }

    @Override
    public synchronized boolean recordRefund(UUID id, Instant at) {
      QaReading r = readings.get(id);
      if (r == null || !r.refundedAfterOutcome() || r.refundedAt() != null) {
        return false;
      }
      readings.put(id, r.withRefundedAt(at));
      return true;
    }

    @Override
    public synchronized boolean recordNotCharged(UUID id) {
      QaReading r = readings.get(id);
      if (r == null || !r.refundedAfterOutcome() || r.refundedAt() != null) {
        return false;
      }
      readings.put(id, r.withCreditSource(null).withLastError("refund:not_charged"));
      return true;
    }

    @Override
    public boolean markRetrying(
        UUID id, int attempts, Instant nextAttemptAt, Instant retryUntil, String lastError) {
      return transition(
          id, QaStatus.RETRYING, r -> r.withRetry(attempts, nextAttemptAt, retryUntil, lastError));
    }

    @Override
    public boolean markFailed(UUID id, String lastError) {
      boolean ok =
          transition(
              id, QaStatus.FAILED, r -> r.withStatus(QaStatus.FAILED).withLastError(lastError));
      if (ok) {
        clearPrompt(id, 0);
      }
      return ok;
    }

    @Override
    public boolean markAnswered(UUID id, Instant at, AnswerSource source) {
      return transition(
          id,
          QaStatus.ANSWERED,
          r -> r.withStatus(QaStatus.ANSWERED).withAnsweredAt(at).withAnswerSource(source));
    }

    @Override
    public synchronized boolean answerMessage(
        UUID readingId,
        int seq,
        byte[] answerEnc,
        String provider,
        List<String> usedKeys,
        Instant at) {
      for (int i = 0; i < messages.size(); i++) {
        StoredMessage m = messages.get(i);
        if (m.readingId().equals(readingId) && m.seq() == seq && m.answerEnc() == null) {
          messages.set(
              i,
              new StoredMessage(
                  readingId,
                  seq,
                  m.clientMessageId(),
                  m.questionEnc(),
                  answerEnc,
                  null,
                  m.createdAt(),
                  at));
          providers.put(readingId + ":" + seq, provider);
          return true;
        }
      }
      return false;
    }

    private void clearPrompt(UUID readingId, int seq) {
      for (int i = 0; i < messages.size(); i++) {
        StoredMessage m = messages.get(i);
        if (m.readingId().equals(readingId) && m.seq() == seq) {
          messages.set(
              i,
              new StoredMessage(
                  readingId,
                  seq,
                  m.clientMessageId(),
                  m.questionEnc(),
                  m.answerEnc(),
                  null,
                  m.createdAt(),
                  m.answeredAt()));
        }
      }
    }

    @Override
    public List<StoredMessage> messages(UUID readingId) {
      return messages.stream()
          .filter(m -> m.readingId().equals(readingId))
          .sorted(Comparator.comparingInt(StoredMessage::seq))
          .toList();
    }

    @Override
    public Optional<StoredMessage> messageByClientId(UUID clientMessageId) {
      return messages.stream().filter(m -> m.clientMessageId().equals(clientMessageId)).findFirst();
    }

    @Override
    public boolean insertMessage(UUID readingId, NewMessage message, Instant at) {
      if (messageByClientId(message.clientMessageId()).isPresent()) {
        return false;
      }
      messages.add(
          new StoredMessage(
              readingId,
              message.seq(),
              message.clientMessageId(),
              message.questionEnc(),
              null,
              message.promptEnc(),
              at,
              null));
      return true;
    }

    @Override
    public synchronized boolean deleteUnansweredMessage(UUID readingId, int seq) {
      return messages.removeIf(
          m ->
              m.readingId().equals(readingId)
                  && m.seq() == seq
                  && seq > 0
                  && m.answerEnc() == null);
    }

    /**
     * As the JDBC adapter: used a free chat (pending, or a model answer); refusals, redirects,
     * extractive answers and a relative's reading never do.
     */
    private boolean countedFree(QaReading r, Instant since) {
      return r.kind() == QaKind.FREE
          && (r.status() == QaStatus.PENDING
              || (r.status() == QaStatus.ANSWERED && !r.extractive()))
          && r.relativeId() == null
          && !r.createdAt().isBefore(since);
    }

    @Override
    public int countFreeBySubject(UUID subjectId, Instant since) {
      return (int)
              readings.values().stream()
                  .filter(r -> r.subjectId().equals(subjectId) && countedFree(r, since))
                  .count()
          + freeFollowUps(r -> r.subjectId().equals(subjectId), false, since)
          + (int)
              deletedFree.stream()
                  .filter(r -> r.subjectId().equals(subjectId) && !r.createdAt().isBefore(since))
                  .count();
    }

    @Override
    public int countFreeByChart(String chartHash, Instant since) {
      return (int)
              readings.values().stream()
                  .filter(r -> r.chartHash().equals(chartHash) && countedFree(r, since))
                  .count()
          + freeFollowUps(r -> r.chartHash().equals(chartHash), false, since)
          + (int)
              deletedFree.stream()
                  .filter(r -> r.chartHash().equals(chartHash) && !r.createdAt().isBefore(since))
                  .count();
    }

    /** As the JDBC adapter: follow-ups asked since {@code since} on matching FREE readings. */
    private synchronized int freeFollowUps(
        java.util.function.Predicate<QaReading> match, boolean pendingOnly, Instant since) {
      return (int)
          messages.stream()
              .filter(m -> m.seq() > 0 && !m.createdAt().isBefore(since))
              .filter(m -> !pendingOnly || m.answerEnc() == null)
              .filter(
                  m ->
                      pendingOnly
                          || readings.get(m.readingId()) == null
                          || readings.get(m.readingId()).relativeId() == null)
              .filter(
                  m -> {
                    QaReading r = readings.get(m.readingId());
                    return r != null && r.kind() == QaKind.FREE && match.test(r);
                  })
              .count();
    }

    /** qa_free_call: reading id, subject, chart, at. */
    record FreeCall(UUID readingId, UUID subjectId, String chartHash, Instant at) {}

    final List<FreeCall> freeCalls = new ArrayList<>();

    private synchronized int freeCalls(
        java.util.function.Predicate<FreeCall> match, Instant since) {
      return (int) freeCalls.stream().filter(c -> !c.at().isBefore(since)).filter(match).count();
    }

    @Override
    public synchronized void recordFreeFollowUpCall(UUID readingId, Instant at) {
      QaReading r = readings.get(readingId);
      if (r != null && r.kind() == QaKind.FREE) {
        freeCalls.add(new FreeCall(readingId, r.subjectId(), r.chartHash(), at));
      }
    }

    /** As COUNTED_FREE_MODEL: pending, or a model produced a completion, whatever was shown. */
    private boolean countedModel(QaReading r, Instant since) {
      return r.kind() == QaKind.FREE
          && (r.status() == QaStatus.PENDING || modelCalled.contains(r.id()))
          && !r.createdAt().isBefore(since);
    }

    @Override
    public int countFreeGlobal(Instant since) {
      return (int) readings.values().stream().filter(r -> countedModel(r, since)).count()
          + freeFollowUps(r -> true, true, since)
          + freeCalls(c -> true, since);
    }

    @Override
    public int countFreeModelBySubject(UUID subjectId, Instant since) {
      return (int)
              readings.values().stream()
                  .filter(r -> r.subjectId().equals(subjectId) && countedModel(r, since))
                  .count()
          + freeFollowUps(r -> r.subjectId().equals(subjectId), true, since)
          + freeCalls(c -> c.subjectId().equals(subjectId), since);
    }

    @Override
    public int countFreeModelByChart(String chartHash, Instant since) {
      return (int)
              readings.values().stream()
                  .filter(r -> r.chartHash().equals(chartHash) && countedModel(r, since))
                  .count()
          + freeFollowUps(r -> r.chartHash().equals(chartHash), true, since)
          + freeCalls(c -> c.chartHash().equals(chartHash), since);
    }

    @Override
    public synchronized void markModelCalled(UUID id) {
      modelCalled.add(id);
    }

    @Override
    public void lockChart(String chartHash) {
      locks.add("chart:" + chartHash);
    }

    @Override
    public List<Listed> listBySubject(UUID subjectId, int limit) {
      return readings.values().stream()
          .filter(r -> r.subjectId().equals(subjectId))
          .sorted(Comparator.comparing(QaReading::createdAt).reversed())
          .limit(limit)
          .map(
              r ->
                  new Listed(
                      r,
                      countFollowUps(r.id()),
                      messages(r.id()).stream()
                          .filter(m -> m.seq() == 0)
                          .map(StoredMessage::questionEnc)
                          .findFirst()
                          .orElse(null)))
          .toList();
    }

    @Override
    public int countFollowUps(UUID readingId) {
      return (int) messages(readingId).stream().filter(m -> m.seq() > 0).count();
    }

    @Override
    public int countRefusedSince(UUID subjectId, Instant since) {
      return (int)
          readings.values().stream()
              .filter(r -> r.subjectId().equals(subjectId))
              .filter(r -> r.status() == QaStatus.REFUSED && !r.createdAt().isBefore(since))
              .count();
    }

    @Override
    public boolean anyInProgress(UUID subjectId) {
      return readings.values().stream().anyMatch(r -> r.subjectId().equals(subjectId) && r.owed());
    }

    @Override
    public synchronized int deleteSettledBySubject(UUID subjectId) {
      List<UUID> ids =
          readings.values().stream()
              .filter(r -> r.subjectId().equals(subjectId) && !r.owed())
              .map(QaReading::id)
              .toList();
      // as the JDBC adapter: counted free chats stay counted after the delete
      for (UUID id : ids) {
        QaReading r = readings.get(id);
        if (countedFree(r, Instant.EPOCH)) {
          deletedFree.add(r);
        }
      }
      ids.stream().filter(id -> readings.get(id).kind() == QaKind.PAID).forEach(tombstones::add);
      ids.forEach(this::remove);
      return ids.size();
    }

    /** Counted free readings the user deleted (qa_free_deleted). */
    final List<QaReading> deletedFree = new ArrayList<>();

    /** First free chat per subject ("s:") and chart ("c:") (qa_free_seen). */
    final Map<String, Instant> freeSeen = new HashMap<>();

    @Override
    public boolean freeUsedBefore(UUID subjectId, String chartHash, Instant since) {
      Instant s = freeSeen.get("s:" + subjectId);
      Instant c = chartHash == null ? null : freeSeen.get("c:" + chartHash);
      return (s != null && s.isBefore(since)) || (c != null && c.isBefore(since));
    }

    @Override
    public void markFreeUsed(UUID subjectId, String chartHash, Instant at) {
      freeSeen.putIfAbsent("s:" + subjectId, at);
      freeSeen.putIfAbsent("c:" + chartHash, at);
    }

    /** Deleted PAID reading ids (qa_deleted_reading). */
    final java.util.Set<UUID> tombstones = new java.util.HashSet<>();

    @Override
    public synchronized int moveGuestReadings(UUID guestId, UUID accountId) {
      int moved = 0;
      for (QaReading r : List.copyOf(readings.values())) {
        if (r.subjectKind().equals("guest") && r.subjectId().equals(guestId)) {
          readings.put(
              r.id(),
              new QaReading(
                  r.id(),
                  "account",
                  accountId,
                  r.kind(),
                  r.topicKey(),
                  r.lang(),
                  r.chartHash(),
                  r.status(),
                  r.refusalReason(),
                  r.creditSource(),
                  r.attempts(),
                  r.nextAttemptAt(),
                  r.retryUntil(),
                  r.lastError(),
                  r.createdAt(),
                  r.answeredAt(),
                  r.refundedAt(),
                  r.answerSource()));
          moved++;
        }
      }
      return moved;
    }

    @Override
    public boolean deletedPaid(UUID id) {
      return tombstones.contains(id);
    }

    // ---- jobs (Task 6) ----

    Instant purgedCacheBefore;

    private QaReading withNext(QaReading r, Instant next) {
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
          r.creditSource(),
          r.attempts(),
          next,
          r.retryUntil(),
          r.lastError(),
          r.createdAt(),
          r.answeredAt(),
          r.refundedAt(),
          r.answerSource());
    }

    private synchronized Optional<QaReading> claim(
        java.util.function.Predicate<QaReading> due, Instant leaseUntil, UUID claim) {
      Optional<QaReading> next =
          readings.values().stream()
              .filter(due)
              .min(Comparator.comparing(QaReading::createdAt))
              .map(r -> withNext(r, leaseUntil));
      next.ifPresent(
          r -> {
            readings.put(r.id(), r);
            claims.put(r.id(), claim);
          });
      return next;
    }

    @Override
    public Optional<QaReading> claimNextDue(Instant now, Instant leaseUntil, UUID claim) {
      return claim(
          r ->
              r.status() == QaStatus.RETRYING
                  && r.nextAttemptAt() != null
                  && !r.nextAttemptAt().isAfter(now),
          leaseUntil,
          claim);
    }

    @Override
    public Optional<QaReading> claimNextRefund(Instant now, Instant leaseUntil, UUID claim) {
      return claim(
          r ->
              r.status() == QaStatus.REFUND_PENDING
                  && (r.nextAttemptAt() == null || !r.nextAttemptAt().isAfter(now)),
          leaseUntil,
          claim);
    }

    @Override
    public synchronized int requeueStalePending(
        Instant olderThan, Instant now, java.time.Duration retryWindow) {
      List<QaReading> stale =
          readings.values().stream()
              .filter(
                  r ->
                      r.kind() == QaKind.PAID
                          && r.status() == QaStatus.PENDING
                          && r.creditSource() != null
                          && r.createdAt().isBefore(olderThan))
              .toList();
      for (QaReading r : stale) {
        readings.put(
            r.id(),
            r.withRetry(
                Math.max(r.attempts(), 1),
                now,
                r.retryUntil() != null ? r.retryUntil() : r.createdAt().plus(retryWindow),
                "stale_pending"));
      }
      return stale.size();
    }

    @Override
    public List<UUID> unrefundedRefusals(Instant olderThan, int limit) {
      return readings.values().stream()
          .filter(
              r ->
                  r.kind() == QaKind.PAID
                      && r.refundedAfterOutcome()
                      && r.creditSource() != null
                      && r.refundedAt() == null
                      && r.createdAt().isBefore(olderThan))
          .limit(limit)
          .map(QaReading::id)
          .toList();
    }

    @Override
    public List<QaReading> staleUncharged(Instant olderThan, int limit) {
      return readings.values().stream()
          .filter(
              r ->
                  r.status() == QaStatus.PENDING
                      && r.creditSource() == null
                      && r.createdAt().isBefore(olderThan))
          .limit(limit)
          .toList();
    }

    @Override
    public boolean markRefunded(UUID id, UUID claim, Instant at) {
      if (!claim.equals(claims.get(id))) {
        return false;
      }
      boolean ok =
          transition(
              id,
              QaStatus.REFUNDED,
              r -> withNext(r.withStatus(QaStatus.REFUNDED).withRefundedAt(at), null));
      if (ok) {
        clearPrompt(id, 0);
      }
      return ok;
    }

    @Override
    public synchronized int purgeFree(Instant before) {
      freeCalls.removeIf(c -> c.at().isBefore(before));
      List<UUID> ids =
          readings.values().stream()
              .filter(r -> r.kind() == QaKind.FREE && r.createdAt().isBefore(before) && !r.owed())
              .map(QaReading::id)
              .toList();
      ids.forEach(this::remove);
      return ids.size();
    }

    @Override
    public int purgeCache(Instant before) {
      purgedCacheBefore = before;
      return 0;
    }
  }
}
