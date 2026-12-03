package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.core.application.llm.AllProvidersExhaustedException;
import dev.platform.reading.core.application.llm.LlmCompletion;
import dev.platform.reading.core.application.llm.LlmGateway;
import dev.platform.reading.core.application.llm.LlmMessage;
import dev.platform.reading.core.application.llm.LlmRequest;
import dev.platform.reading.core.application.llm.LlmTier;
import dev.platform.reading.core.application.qa.AccountRequiredException;
import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.ConsumeOutcome;
import dev.platform.reading.core.application.qa.FreeQuota;
import dev.platform.reading.core.application.qa.IdentitySubject;
import dev.platform.reading.core.application.qa.PromptCodec;
import dev.platform.reading.core.application.qa.QaAnswerCachePort;
import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaMetricsPort;
import dev.platform.reading.core.application.qa.QaNotFoundException;
import dev.platform.reading.core.application.qa.QaReading;
import dev.platform.reading.core.application.qa.QaRepositoryPort;
import dev.platform.reading.core.application.qa.QaRepositoryPort.NewMessage;
import dev.platform.reading.core.application.qa.QaRepositoryPort.StoredMessage;
import dev.platform.reading.core.application.qa.QaSettings;
import dev.platform.reading.core.application.qa.QaStatus;
import dev.platform.reading.core.application.qa.QaStore;
import dev.platform.reading.core.application.qa.QaTextCipherPort;
import dev.platform.reading.core.application.qa.RefundOutcome;
import dev.platform.reading.core.application.qa.RetryBackoff;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.GuardResult;
import dev.platform.reading.core.domain.qa.PiiScrubber;
import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.core.domain.qa.Sentinel;
import dev.platform.reading.core.domain.qa.Turn;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.ChartResult;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.application.qa.QaOutcome.Answered;
import dev.platform.reading.tuvi.application.qa.QaOutcome.Busy;
import dev.platform.reading.tuvi.application.qa.QaOutcome.Queued;
import dev.platform.reading.tuvi.application.qa.QaOutcome.Refused;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.qa.AnswerFilter;
import dev.platform.reading.tuvi.domain.qa.ExtractiveAnswer;
import dev.platform.reading.tuvi.domain.qa.PromptBuilder;
import dev.platform.reading.tuvi.domain.qa.PromptKind;
import dev.platform.reading.tuvi.domain.qa.QaContext;
import dev.platform.reading.tuvi.domain.qa.QaContextBuilder;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.QuestionGuard;
import dev.platform.reading.tuvi.domain.qa.QuestionIntent;
import dev.platform.reading.tuvi.domain.qa.QuestionNormalizer;
import dev.platform.reading.tuvi.domain.qa.QuestionScope;
import dev.platform.reading.tuvi.domain.qa.TimingIntent;
import dev.platform.reading.tuvi.domain.qa.YearFact;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Paid questions, free chats and follow-ups (spec §14, §15). {@link #prepare} runs on the request
 * thread: validation, identity, guard, chart and (for PAID) the charge, so every failure there is a
 * plain HTTP problem and nothing is charged unless the question will reach the model. {@link
 * #generate} runs on the Q&A executor and never charges. Logs carry ids, kinds, topics, statuses
 * and provider ids only.
 */
public class QaService {

  private static final Logger LOG = LoggerFactory.getLogger(QaService.class);

  static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
  static final String LANG = "vi";
  static final int MAX_FOLLOW_UPS = 2;
  static final int MAX_SNIPPETS = 12;
  static final int MAX_SNIPPET_CHARS = 3500;
  static final double TEMPERATURE = 0.6;
  static final Duration FIRST_RETRY = RetryBackoff.next(1);
  static final int HISTORY_LIMIT = 50;

  private final IdentityPort identity;
  private final ChartPort charts;
  private final KnowledgePort knowledge;
  private final LlmGateway gateway;
  private final QaRepositoryPort repo;
  private final QaStore store;
  private final QaAnswerCachePort cache;
  private final QaTextCipherPort cipher;
  private final QaFrames frames;
  private final Clock clock;
  private final QaSettings settings;
  private final QaMetricsPort metrics;

  public QaService(
      IdentityPort identity,
      ChartPort charts,
      KnowledgePort knowledge,
      LlmGateway gateway,
      QaRepositoryPort repo,
      QaStore store,
      QaAnswerCachePort cache,
      QaTextCipherPort cipher,
      QaFrames frames,
      Clock clock,
      QaSettings settings) {
    this(
        identity,
        charts,
        knowledge,
        gateway,
        repo,
        store,
        cache,
        cipher,
        frames,
        clock,
        settings,
        QaMetricsPort.NOOP);
  }

  public QaService(
      IdentityPort identity,
      ChartPort charts,
      KnowledgePort knowledge,
      LlmGateway gateway,
      QaRepositoryPort repo,
      QaStore store,
      QaAnswerCachePort cache,
      QaTextCipherPort cipher,
      QaFrames frames,
      Clock clock,
      QaSettings settings,
      QaMetricsPort metrics) {
    this.metrics = metrics;
    this.identity = identity;
    this.charts = charts;
    this.knowledge = knowledge;
    this.gateway = gateway;
    this.repo = repo;
    this.store = store;
    this.cache = cache;
    this.cipher = cipher;
    this.frames = frames;
    this.clock = clock;
    this.settings = settings;
  }

  // ---------------------------------------------------------------- new questions

  /**
   * Validation, identity, replay, guard, profile, chart, insert and, for PAID, the charge. A
   * returned {@link Prepared.Job} is stored (and charged when PAID) and must be passed to {@link
   * #generate} or {@link #rejected}.
   */
  public Prepared prepare(AskCommand cmd) {
    if (!LANG.equals(cmd.lang())) {
      throw new QaInvalidRequestException("lang");
    }
    GuardResult guard = QuestionGuard.check(cmd.question());
    if (guard instanceof GuardResult.Invalid invalid) {
      throw new QaInvalidRequestException(invalid.field());
    }
    IdentitySubject subject = identity.whoAmI(cmd.bearer());
    if (cmd.kind() == QaKind.PAID && subject.guest()) {
      throw new AccountRequiredException();
    }
    Optional<QaReading> existing = repo.find(cmd.readingId());
    if (existing.isPresent()) {
      return replay(existing.get(), subject);
    }
    if (repo.deletedPaid(cmd.readingId())) {
      // identity's consume is idempotent per reading id: reusing a deleted PAID id would get a
      // new paid answer without a new charge. The tombstone commits with the delete, so a
      // reading missing from find() above is already visible here.
      LOG.info("qa deleted reading id reused reading_id={}", cmd.readingId());
      throw new QaConflictException("reading_conflict");
    }
    String question = QuestionNormalizer.clean(cmd.question());
    if (guard instanceof GuardResult.Refused refused) {
      metrics.scope(QuestionScope.Scope.OUT_OF_SCOPE.wire());
      return refuse(cmd, subject, question, refused.reason());
    }
    String sanitized = ((GuardResult.Ok) guard).sanitized();
    // decided before the profile, the chart or any model call; a refusal or redirect is never
    // charged and never counted as a free chat
    QuestionScope.Decision decision = QuestionScope.decision(sanitized);
    QuestionScope.Scope scope = decision.scope();
    metrics.scope(scope.wire());
    if (scope == QuestionScope.Scope.OUT_OF_SCOPE) {
      return refuse(cmd, subject, question, RefusalReason.OFF_TOPIC);
    }
    if (scope == QuestionScope.Scope.DAILY_TRIVIA) {
      return refuse(cmd, subject, question, RefusalReason.DAILY_TRIVIA);
    }
    Birth birth =
        identity.profile(cmd.bearer()).orElseThrow(() -> new QaConflictException("no_profile"));
    ChartResult chart = charts.chart(birth);
    Timing timing = timing(cmd.topic(), birth, sanitized);

    Instant now = clock.instant();
    UUID id = cmd.readingId();
    PromptKind promptKind = cmd.kind() == QaKind.PAID ? PromptKind.PAID : PromptKind.FREE;
    Built built = build(chart, timing, cmd.topic(), sanitized, List.of(), promptKind);
    String cacheKey =
        cacheKey(chart.chartHash(), cmd.topic(), cmd.kind(), sanitized, timing.currentYear());
    QaReading reading =
        QaReading.create(
            id,
            subject,
            cmd.kind(),
            cmd.topic().name(),
            LANG,
            chart.chartHash(),
            QaStatus.PENDING,
            null,
            now);
    NewMessage first =
        new NewMessage(
            0,
            id,
            cipher.encrypt(aad(id, 0), question),
            cipher.encrypt(promptAad(id, 0), PromptCodec.encode(built.prompt())));
    int followUps = cmd.kind() == QaKind.PAID ? MAX_FOLLOW_UPS : 0;

    if (cmd.kind() == QaKind.FREE) {
      QaStore.FreeInsert inserted = store.insertFree(reading, first, settings, vnMidnight(now));
      if (inserted == QaStore.FreeInsert.BUSY || inserted == QaStore.FreeInsert.MODEL_LIMIT) {
        LOG.info(
            "qa free {} reached reading_id={}",
            inserted == QaStore.FreeInsert.BUSY ? "global cap" : "model call limit",
            id);
        return new Prepared.Immediate(id, cmd.kind(), cmd.topic(), 0, new Busy(frames.busy()));
      }
      if (inserted == QaStore.FreeInsert.DUPLICATE) {
        throw new QaConflictException("reading_in_progress");
      }
    } else {
      if (!store.insert(reading, first)) {
        throw new QaConflictException("reading_in_progress");
      }
      charge(subject, id, cmd.topic());
    }
    // the matched intent id only, never the question
    String intent = QuestionIntent.detect(sanitized).primary();
    metrics.intent(intent);
    LOG.info(
        "qa reading accepted reading_id={} kind={} topic={} intent={} scope={} status=PENDING",
        id,
        cmd.kind(),
        cmd.topic(),
        intent,
        scope.wire());
    return new Prepared.Job(
        id,
        cmd.kind(),
        cmd.topic(),
        followUps,
        0,
        now,
        built.prompt(),
        built.usedKeys(),
        cacheKey,
        built.extractive(),
        decision);
  }

  private void charge(IdentitySubject subject, UUID id, QaTopic topic) {
    ConsumeOutcome outcome;
    try {
      outcome = identity.consume(subject.id(), id, topic);
    } catch (RuntimeException e) {
      // a timeout may still have charged: compensate with a refund (retry job)
      if (repo.markRefundPending(
          id, "consume_unavailable", clock.instant().plus(settings.consumeRefundGrace()))) {
        LOG.warn("qa consume failed, refund pending reading_id={}", id);
      } else {
        skipped(id, "REFUND_PENDING");
      }
      throw e;
    }
    switch (outcome) {
      case ConsumeOutcome.Charged charged -> {
        if (!repo.markCharged(id, charged.source())) {
          // the PENDING row is gone or moved: never keep a charge without a reading to answer
          skipped(id, "charged");
          refundOrphan(id);
          throw new QaConflictException("reading_in_progress");
        }
      }
      case ConsumeOutcome.Refused refused -> {
        if (!repo.deleteUncharged(id)) {
          skipped(id, "deleted");
        }
        LOG.info("qa consume refused reading_id={} reason={}", id, refused.reason());
        throw new QaConflictException(refused.reason());
      }
    }
  }

  /**
   * Refunds a charge whose reading row could not be marked; logged for the operator if it fails.
   */
  private void refundOrphan(UUID id) {
    try {
      identity.refund(id);
    } catch (RuntimeException e) {
      LOG.error("qa charged reading without row, refund failed reading_id={}", id);
    }
  }

  private Prepared replay(QaReading r, IdentitySubject subject) {
    if (!r.subjectId().equals(subject.id())) {
      throw new QaConflictException("reading_conflict");
    }
    QaTopic topic = QaTopic.valueOf(r.topicKey());
    int left = followUpsLeft(r, repo.countFollowUps(r.id()));
    // a knowledge-base answer was delivered: it replays as such whatever its refund did since
    if (r.extractive()) {
      StoredMessage first = repo.messages(r.id()).getFirst();
      return new Prepared.Immediate(
          r.id(),
          r.kind(),
          topic,
          0,
          storedAnswer(r, 0, cipher.decrypt(aad(r.id(), 0), first.answerEnc()), 0));
    }
    QaOutcome outcome =
        switch (r.status()) {
          case ANSWERED -> {
            StoredMessage first = repo.messages(r.id()).getFirst();
            yield storedAnswer(r, 0, cipher.decrypt(aad(r.id(), 0), first.answerEnc()), left);
          }
          case REFUSED -> refusedOutcome(r.id(), RefusalReason.valueOf(r.refusalReason()), topic);
          case RETRYING, REFUND_PENDING -> new Queued(r.id(), r.retryUntil(), frames.queued());
          case REFUNDED, FAILED -> throw new QaConflictException("reading_refunded");
          case PENDING -> throw new QaConflictException("reading_in_progress");
        };
    return new Prepared.Immediate(r.id(), r.kind(), topic, left, outcome);
  }

  private Prepared refuse(
      AskCommand cmd, IdentitySubject subject, String question, RefusalReason reason) {
    UUID id = cmd.readingId();
    QaReading reading =
        QaReading.create(
            id,
            subject,
            cmd.kind(),
            cmd.topic().name(),
            LANG,
            "",
            QaStatus.REFUSED,
            reason.name(),
            clock.instant());
    NewMessage first = new NewMessage(0, id, cipher.encrypt(aad(id, 0), question), null);
    if (!store.insert(reading, first)) {
      throw new QaConflictException("reading_in_progress");
    }
    LOG.info(
        "qa question refused reading_id={} kind={} topic={} reason={}",
        id,
        cmd.kind(),
        cmd.topic(),
        reason);
    return new Prepared.Immediate(
        id, cmd.kind(), cmd.topic(), 0, refusedOutcome(id, reason, cmd.topic()));
  }

  // ---------------------------------------------------------------- follow-ups

  /** A follow-up on the caller's own answered PAID reading; never calls identity's credits. */
  public Prepared prepareFollowUp(FollowUpCommand cmd) {
    GuardResult guard = QuestionGuard.check(cmd.question());
    if (guard instanceof GuardResult.Invalid invalid) {
      throw new QaInvalidRequestException(invalid.field());
    }
    IdentitySubject subject = identity.whoAmI(cmd.bearer());
    QaReading reading =
        repo.find(cmd.readingId())
            .filter(r -> r.subjectId().equals(subject.id()))
            .orElseThrow(QaNotFoundException::new);
    Optional<StoredMessage> prior = repo.messageByClientId(cmd.messageId());
    if (prior.isPresent()) {
      return replayMessage(reading, prior.get());
    }
    // an extractive answer is refunded and offers no follow-ups
    if (reading.kind() != QaKind.PAID
        || reading.status() != QaStatus.ANSWERED
        || reading.extractive()) {
      throw new QaConflictException("reading_not_answered");
    }
    int used = repo.countFollowUps(reading.id());
    if (used >= MAX_FOLLOW_UPS) {
      throw new QaConflictException("follow_ups_exhausted");
    }
    QaTopic topic = QaTopic.valueOf(reading.topicKey());
    if (guard instanceof GuardResult.Refused refused) {
      LOG.info("qa follow-up refused reading_id={} reason={}", reading.id(), refused.reason());
      return new Prepared.Immediate(
          reading.id(),
          reading.kind(),
          topic,
          MAX_FOLLOW_UPS - used,
          refusedOutcome(reading.id(), refused.reason(), topic));
    }
    String sanitized = ((GuardResult.Ok) guard).sanitized();
    String question = QuestionNormalizer.clean(cmd.question());
    Birth birth =
        identity.profile(cmd.bearer()).orElseThrow(() -> new QaConflictException("no_profile"));
    ChartResult chart = charts.chart(birth);
    Timing timing = timing(topic, birth, sanitized);

    Instant now = clock.instant();
    UUID id = reading.id();
    QaStore.FollowUpSlot slot =
        store.reserveFollowUp(
            id,
            subject.id(),
            cmd.messageId(),
            seq ->
                new NewMessage(seq, cmd.messageId(), cipher.encrypt(aad(id, seq), question), null),
            now);
    return switch (slot) {
      case QaStore.FollowUpSlot.Replay replay -> replayMessage(reading, replay.message());
      case QaStore.FollowUpSlot.Reserved reserved -> {
        List<Turn> history = new ArrayList<>();
        for (StoredMessage m : reserved.earlier()) {
          if (m.answerEnc() != null) {
            history.add(
                new Turn(
                    sanitize(cipher.decrypt(aad(id, m.seq()), m.questionEnc())),
                    cipher.decrypt(aad(id, m.seq()), m.answerEnc())));
          }
        }
        Built built = build(chart, timing, topic, sanitized, history, PromptKind.FOLLOW_UP);
        LOG.info("qa follow-up accepted reading_id={} seq={}", id, reserved.seq());
        yield new Prepared.Job(
            id,
            reading.kind(),
            topic,
            MAX_FOLLOW_UPS - reserved.seq(),
            reserved.seq(),
            now,
            built.prompt(),
            built.usedKeys(),
            null);
      }
    };
  }

  private Prepared replayMessage(QaReading reading, StoredMessage m) {
    if (!m.readingId().equals(reading.id())) {
      throw new QaConflictException("reading_conflict");
    }
    if (m.answerEnc() == null) {
      throw new QaConflictException("reading_in_progress");
    }
    int left = Math.max(0, MAX_FOLLOW_UPS - m.seq());
    return new Prepared.Immediate(
        reading.id(),
        reading.kind(),
        QaTopic.valueOf(reading.topicKey()),
        left,
        new Answered(
            reading.id(),
            m.seq(),
            cipher.decrypt(aad(reading.id(), m.seq()), m.answerEnc()),
            disclaimer(),
            left));
  }

  // ---------------------------------------------------------------- generation

  /**
   * Cache, model (one regeneration on a filter reject), sentinels and the answer filter. On an
   * unexpected exception a charged reading goes {@code RETRYING} and the exception is rethrown.
   */
  public QaOutcome generate(Prepared.Job job) {
    try {
      return doGenerate(job);
    } catch (RuntimeException e) {
      LOG.warn(
          "qa generation failed reading_id={} error={}",
          job.readingId(),
          e.getClass().getSimpleName());
      try {
        failure(job, "internal");
      } catch (RuntimeException secondary) {
        LOG.warn(
            "qa failure bookkeeping failed reading_id={} error={}",
            job.readingId(),
            secondary.getClass().getSimpleName());
      }
      throw e;
    }
  }

  /** The executor refused the job (queue full): handled like a model failure. */
  public QaOutcome rejected(Prepared.Job job) {
    LOG.warn("qa executor full reading_id={}", job.readingId());
    return failure(job, "executor_full");
  }

  private QaOutcome doGenerate(Prepared.Job job) {
    Optional<String> cached = cached(job);
    if (cached.isPresent()) {
      return answered(job, cached.get(), "cache", List.of(), false);
    }
    Attempt attempt = attempt(job);
    if (!(attempt instanceof Attempt.Failed f) || f.modelCalled()) {
      // counted by the free abuse limit and the global cap, whatever the user is shown
      repo.markModelCalled(job.readingId());
    }
    return switch (attempt) {
      case Attempt.Text text -> answered(job, text.text(), text.provider(), job.usedKeys(), true);
      case Attempt.Declined declined -> declined(job, declined);
      case Attempt.Failed failed ->
          extractiveFits(job)
              ? extractiveAnswer(job, failed.code(), null)
              : failure(job, failed.code());
    };
  }

  /**
   * A model decline. An anchored in-scope question (a tử vi term or a time/area word, under a topic
   * chip) is never refused: it falls back to the knowledge-base answer.
   */
  private QaOutcome declined(Prepared.Job job, Attempt.Declined d) {
    // an ambiguous question, or one that matched only an intent word (no tử vi term, no time or
    // area word: "đậu phụ"), may be ruled out by the model
    boolean ruledOut =
        d.reason() == RefusalReason.OFF_TOPIC
            && (job.scope().scope() == QuestionScope.Scope.AMBIGUOUS || !job.scope().anchored());
    if (!ruledOut && extractiveFits(job)) {
      return extractiveAnswer(job, "declined:" + d.reason(), d.provider());
    }
    return sentinelRefusal(job, d.reason(), d.provider());
  }

  /**
   * A first question with a filtered knowledge-base answer at hand. One without any snippet (chart
   * facts only) serves a free chat; a paid question waits for a model instead (the retry path).
   */
  private static boolean extractiveFits(Prepared.Job job) {
    return !job.followUp()
        && job.extractive() != null
        && (job.extractive().material() || job.kind() == QaKind.FREE);
  }

  /**
   * Stores the answer compiled from the knowledge base ({@code ANSWERED}, source extractive): a
   * free chat is not counted, a paid credit is refunded (as for a model refusal), no follow-ups.
   * Logged with the reason code and the provider that declined (if any), never text.
   */
  private QaOutcome extractiveAnswer(Prepared.Job job, String code, String declinedBy) {
    UUID id = job.readingId();
    // no snippet at all: the chart facts only, kept apart so the note stays right on replay
    AnswerSource source =
        job.extractive().material() ? AnswerSource.EXTRACTIVE : AnswerSource.FACTS;
    if (!store.answer(
        id,
        0,
        cipher.encrypt(aad(id, 0), job.extractive().text()),
        source.wire(),
        job.usedKeys(),
        clock.instant(),
        source)) {
      skipped(id, "ANSWERED (" + source.wire() + ")");
      return settled(job);
    }
    metrics.answered(source);
    LOG.info(
        "qa answered reading_id={} kind={} topic={} seq=0 provider={} source={}"
            + " reason={} declined_by={} status=ANSWERED",
        id,
        job.kind(),
        job.topic(),
        source.wire(),
        source.wire(),
        code,
        declinedBy == null ? "none" : declinedBy);
    if (job.kind() == QaKind.PAID) {
      refundAfterOutcome(id);
    }
    return new Answered(id, 0, job.extractive().text(), disclaimer(), 0, source, note(source));
  }

  /** Result of one model attempt (with its one regeneration on a filter reject). */
  private sealed interface Attempt {
    record Text(String text, String provider) implements Attempt {}

    record Declined(RefusalReason reason, String provider) implements Attempt {}

    /** {@code modelCalled}: a model produced a completion first (then filtered out). */
    record Failed(String code, boolean modelCalled) implements Attempt {}
  }

  /** The model, sentinels and the answer filter; never writes to the database. */
  private Attempt attempt(Prepared.Job job) {
    LlmRequest request = request(job);
    String rule = null;
    boolean called = false;
    for (int attempt = 0; attempt < 2; attempt++) {
      LlmCompletion completion;
      try {
        completion = gateway.complete(request);
      } catch (AllProvidersExhaustedException e) {
        gateway.recordAnswer("none", "all_providers_exhausted");
        return new Attempt.Failed("all_providers_exhausted", called);
      }
      called = true;
      Optional<RefusalReason> sentinel = Sentinel.detect(completion.text());
      if (sentinel.isPresent()) {
        gateway.recordAnswer(
            completion.provider(),
            sentinel.get() == RefusalReason.OFF_TOPIC ? "ngoai_pham_vi" : "khong_du_tu_lieu");
        return new Attempt.Declined(sentinel.get(), completion.provider());
      }
      // the years the question named must each be answered (else a reject, retried once)
      FilterResult filtered =
          AnswerFilter.check(
              completion.text(),
              limits(job),
              PromptBuilder.askedYears(job.prompt()),
              PromptBuilder.askedVerdicts(job.prompt()));
      if (filtered instanceof FilterResult.Pass pass) {
        gateway.recordAnswer(completion.provider(), "answered");
        return new Attempt.Text(pass.cleaned(), completion.provider());
      }
      gateway.recordAnswer(completion.provider(), "filter_rejected");
      rule = ((FilterResult.Reject) filtered).rule();
      LOG.info(
          "qa answer rejected reading_id={} provider={} rule={}",
          job.readingId(),
          completion.provider(),
          rule);
    }
    return new Attempt.Failed("filter:" + rule, true);
  }

  // ---------------------------------------------------------------- retry job

  /** What one retry-job attempt did; the retry use case does the status bookkeeping. */
  sealed interface Regeneration {

    /** Answered and stored ({@code RETRYING -> ANSWERED}). */
    record Answered(String provider) implements Regeneration {}

    /** The model declined: the credit is refunded. */
    record Declined(RefusalReason reason, String provider) implements Regeneration {}

    /** The model failed again; {@code code} is the error code. */
    record Failed(String code) implements Regeneration {}

    /** No stored prompt: the question can never be retried, so it is refunded. */
    record NoPrompt() implements Regeneration {}

    /** The reading is gone or no longer {@code RETRYING}: nothing to do. */
    record Settled() implements Regeneration {}
  }

  /**
   * One more model attempt for a {@code RETRYING} reading, from its stored encrypted prompt (no
   * bearer, birth data or chart call needed). The answer is stored only while the job still holds
   * {@code claim}. Never charges or refunds.
   */
  Regeneration regenerate(UUID readingId, UUID claim) {
    Optional<QaReading> found = repo.find(readingId).filter(r -> r.status() == QaStatus.RETRYING);
    if (found.isEmpty()) {
      return new Regeneration.Settled();
    }
    QaReading r = found.get();
    Optional<StoredMessage> first =
        repo.messages(readingId).stream().filter(m -> m.seq() == 0).findFirst();
    if (first.isEmpty() || first.get().promptEnc() == null) {
      return new Regeneration.NoPrompt();
    }
    Prompt prompt =
        PromptCodec.decode(cipher.decrypt(promptAad(readingId, 0), first.get().promptEnc()));
    int followUps = r.kind() == QaKind.PAID ? MAX_FOLLOW_UPS : 0;
    Prepared.Job job =
        new Prepared.Job(
            readingId,
            r.kind(),
            QaTopic.valueOf(r.topicKey()),
            followUps,
            0,
            r.createdAt(),
            prompt,
            List.of(),
            null);
    return switch (attempt(job)) {
      case Attempt.Text text -> {
        if (!store.answerClaimed(
            readingId,
            claim,
            cipher.encrypt(aad(readingId, 0), text.text()),
            text.provider(),
            clock.instant())) {
          skipped(readingId, "ANSWERED (claim lost)");
          yield new Regeneration.Settled();
        }
        metrics.answered(AnswerSource.LLM);
        yield new Regeneration.Answered(text.provider());
      }
      case Attempt.Declined declined ->
          new Regeneration.Declined(declined.reason(), declined.provider());
      case Attempt.Failed failed -> new Regeneration.Failed(failed.code());
    };
  }

  private Optional<String> cached(Prepared.Job job) {
    if (job.cacheKey() == null) {
      return Optional.empty();
    }
    try {
      return cache.find(job.cacheKey()).map(enc -> cipher.decrypt(job.cacheKey(), enc));
    } catch (RuntimeException e) {
      LOG.warn("qa cache lookup failed: {}", e.getClass().getSimpleName());
      return Optional.empty();
    }
  }

  private QaOutcome answered(
      Prepared.Job job, String text, String provider, List<String> keys, boolean putCache) {
    UUID id = job.readingId();
    if (!store.answer(
        id, job.seq(), cipher.encrypt(aad(id, job.seq()), text), provider, keys, clock.instant())) {
      skipped(id, "ANSWERED");
      return settled(job);
    }
    if (job.seq() == 0) {
      metrics.answered(AnswerSource.LLM);
    }
    if (putCache && job.cacheKey() != null) {
      try {
        cache.put(job.cacheKey(), cipher.encrypt(job.cacheKey(), text));
      } catch (RuntimeException e) {
        LOG.warn("qa cache store failed: {}", e.getClass().getSimpleName());
      }
    }
    LOG.info(
        "qa answered reading_id={} kind={} topic={} seq={} provider={} status=ANSWERED",
        id,
        job.kind(),
        job.topic(),
        job.seq(),
        provider);
    return new Answered(id, job.seq(), text, disclaimer(), job.followUpsLeft());
  }

  private QaOutcome sentinelRefusal(Prepared.Job job, RefusalReason reason, String provider) {
    UUID id = job.readingId();
    LOG.info(
        "qa model declined reading_id={} seq={} reason={} provider={}",
        id,
        job.seq(),
        reason,
        provider);
    if (job.followUp()) {
      if (!repo.deleteUnansweredMessage(id, job.seq())) {
        skipped(id, "follow-up refused");
        return settled(job);
      }
      return refusedOutcome(id, reason, job.topic());
    }
    if (!repo.markRefused(id, reason)) {
      skipped(id, "REFUSED");
      return settled(job);
    }
    if (job.kind() == QaKind.PAID) {
      refundAfterOutcome(id);
    }
    return refusedOutcome(id, reason, job.topic());
  }

  private void refundAfterOutcome(UUID id) {
    try {
      RefundOutcome outcome = identity.refund(id);
      boolean recorded =
          outcome == RefundOutcome.REFUNDED
              ? repo.recordRefund(id, clock.instant())
              : repo.recordNotCharged(id);
      if (!recorded) {
        skipped(id, outcome == RefundOutcome.REFUNDED ? "refunded_at" : "not_charged");
      }
    } catch (RuntimeException e) {
      if (repo.markRefundPending(id, "refund_unavailable")) {
        LOG.warn("qa refund pending reading_id={}", id);
      } else {
        skipped(id, "REFUND_PENDING");
      }
    }
  }

  /**
   * Model unavailable, two filter rejects, a full executor or an unexpected error. Each status
   * change is a compare-and-set from {@code PENDING}: a reading that has already moved on
   * (answered, refused, refunded) keeps its state and is reported as it is.
   */
  private QaOutcome failure(Prepared.Job job, String code) {
    UUID id = job.readingId();
    if (job.followUp()) {
      if (!repo.deleteUnansweredMessage(id, job.seq())) {
        skipped(id, "follow-up failure");
        return settled(job);
      }
      LOG.info("qa follow-up failed reading_id={} seq={} error={}", id, job.seq(), code);
      return new Busy(frames.busy());
    }
    if (job.kind() == QaKind.PAID) {
      Instant until = job.createdAt().plus(settings.retryWindow());
      if (!repo.markRetrying(id, 1, clock.instant().plus(FIRST_RETRY), until, code)) {
        skipped(id, "RETRYING");
        return settled(job);
      }
      LOG.info("qa queued reading_id={} status=RETRYING error={}", id, code);
      return new Queued(id, until, frames.queued());
    }
    if (!repo.markFailed(id, code)) {
      skipped(id, "FAILED");
      return settled(job);
    }
    LOG.info("qa free chat failed reading_id={} status=FAILED error={}", id, code);
    return new Busy(frames.busy());
  }

  private static void skipped(UUID id, String target) {
    LOG.warn("qa status change skipped reading_id={} target={}", id, target);
  }

  /** What the user is told about a job whose reading was changed by someone else meanwhile. */
  private QaOutcome settled(Prepared.Job job) {
    UUID id = job.readingId();
    Optional<QaReading> reading = repo.find(id);
    Optional<StoredMessage> message =
        repo.messages(id).stream().filter(m -> m.seq() == job.seq()).findFirst();
    if (reading.isPresent() && message.isPresent() && message.get().answerEnc() != null) {
      QaReading r = reading.get();
      int left = r.extractive() ? 0 : job.followUpsLeft();
      return storedAnswer(
          r, job.seq(), cipher.decrypt(aad(id, job.seq()), message.get().answerEnc()), left);
    }
    if (reading.isEmpty() || job.followUp()) {
      return new Busy(frames.busy());
    }
    QaReading r = reading.get();
    return switch (r.status()) {
      case REFUSED ->
          refusedOutcome(
              id, RefusalReason.valueOf(r.refusalReason()), QaTopic.valueOf(r.topicKey()));
      case RETRYING, REFUND_PENDING, PENDING -> new Queued(id, r.retryUntil(), frames.queued());
      default -> new Busy(frames.busy());
    };
  }

  // ---------------------------------------------------------------- history

  public List<ReadingSummary> list(String bearer) {
    IdentitySubject subject = identity.whoAmI(bearer);
    return repo.listBySubject(subject.id(), HISTORY_LIMIT).stream()
        .map(
            l ->
                new ReadingSummary(
                    l.reading().id(),
                    l.reading().kind(),
                    QaTopic.valueOf(l.reading().topicKey()),
                    shownStatus(l.reading()),
                    l.reading().createdAt(),
                    followUpsLeft(l.reading(), l.followUps())))
        .toList();
  }

  /** Another subject's reading is reported as not found. */
  public ReadingDetail get(String bearer, UUID readingId) {
    IdentitySubject subject = identity.whoAmI(bearer);
    QaReading r =
        repo.find(readingId)
            .filter(x -> x.subjectId().equals(subject.id()))
            .orElseThrow(QaNotFoundException::new);
    List<StoredMessage> stored = repo.messages(r.id());
    List<ReadingDetail.Message> messages = new ArrayList<>();
    for (StoredMessage m : stored) {
      String aad = aad(r.id(), m.seq());
      messages.add(
          new ReadingDetail.Message(
              m.seq(),
              cipher.decrypt(aad, m.questionEnc()),
              m.answerEnc() == null ? null : cipher.decrypt(aad, m.answerEnc()),
              m.createdAt()));
    }
    String notice =
        r.extractive()
            ? note(r.answerSource())
            : switch (r.status()) {
              case RETRYING, REFUND_PENDING -> frames.queued();
              case REFUNDED -> frames.refunded();
              default -> null;
            };
    int followUps = (int) stored.stream().filter(m -> m.seq() > 0).count();
    return new ReadingDetail(
        r.id(),
        r.kind(),
        QaTopic.valueOf(r.topicKey()),
        shownStatus(r),
        r.createdAt(),
        r.retryUntil(),
        followUpsLeft(r, followUps),
        notice,
        disclaimer(),
        List.copyOf(messages),
        r.answerSource());
  }

  public void deleteAll(String bearer) {
    IdentitySubject subject = identity.whoAmI(bearer);
    store.deleteAll(subject.id());
    LOG.info("qa history deleted");
  }

  public FreeQuota freeQuota(String bearer) {
    IdentitySubject subject = identity.whoAmI(bearer);
    int limit = settings.freeDailyPerSubject();
    int used = repo.countFreeBySubject(subject.id(), vnMidnight(clock.instant()));
    return new FreeQuota(limit, used, Math.max(0, limit - used));
  }

  // ---------------------------------------------------------------- helpers

  /** {@code extractive}: the filtered knowledge-base answer, null for follow-ups or a reject. */
  private record Built(Prompt prompt, List<String> usedKeys, Extractive extractive) {}

  /** Context, snippets (first hit per chain, at most 12 and 3,500 chars) and the prompt. */
  private Built build(
      ChartResult chart,
      Timing timing,
      QaTopic topic,
      String sanitized,
      List<Turn> history,
      PromptKind kind) {
    QaContext ctx =
        QaContextBuilder.build(
            chart.chart(),
            timing.layers(),
            topic,
            QuestionNormalizer.normalize(sanitized),
            timing.intent(),
            timing.currentYear());
    ctx = worded(ctx, topic);
    List<String> snippets = new ArrayList<>();
    List<String> keys = new ArrayList<>();
    int chars = 0;
    // each year's Tứ Hóa on the topic's palaces first, labelled with the year it belongs to
    years:
    for (YearFact y : ctx.years()) {
      for (YearSource src : yearSources(y)) {
        if (keys.contains(src.key().value())) {
          continue;
        }
        Optional<String> text = knowledge.find(src.key(), LANG);
        if (text.isEmpty()) {
          continue;
        }
        String snippet =
            y.label() + ", " + src.fact() + ": " + text.get().replace("{", "").replace("}", "");
        if (snippets.size() >= MAX_SNIPPETS || chars + snippet.length() > MAX_SNIPPET_CHARS) {
          break years;
        }
        chars += snippet.length();
        snippets.add(snippet);
        keys.add(src.key().value());
      }
    }
    chains:
    for (List<KnowledgeKey> chain : ctx.lookupChains()) {
      if (snippets.size() >= MAX_SNIPPETS) {
        break;
      }
      for (KnowledgeKey key : chain) {
        Optional<String> text = knowledge.find(key, LANG);
        if (text.isEmpty()) {
          continue;
        }
        if (!keys.contains(key.value())) {
          String snippet = text.get().replace("{", "").replace("}", "");
          if (chars + snippet.length() > MAX_SNIPPET_CHARS) {
            break chains;
          }
          chars += snippet.length();
          snippets.add(snippet);
          keys.add(key.value());
        }
        break;
      }
    }
    Prompt prompt = PromptBuilder.build(topic, LANG, snippets, ctx, sanitized, history, kind);
    Extractive extractive = kind == PromptKind.FOLLOW_UP ? null : extractive(topic, ctx, kind);
    return new Built(prompt, List.copyOf(keys), extractive);
  }

  /**
   * The knowledge-base answer for a first question: per palace the first hit of each of its lookup
   * chains (as for the prompt), composed and filtered like a model answer. Null when it cannot pass
   * the filter; the reason is logged as a rule name only.
   */
  private Extractive extractive(QaTopic topic, QaContext ctx, PromptKind kind) {
    List<List<String>> byPalace = new ArrayList<>();
    List<String> seen = new ArrayList<>();
    List<String> missed = new ArrayList<>();
    int found = 0;
    for (List<List<KnowledgeKey>> chains : ctx.palaceChains()) {
      List<String> own = new ArrayList<>();
      for (List<KnowledgeKey> chain : chains) {
        boolean hit = false;
        for (KnowledgeKey key : chain) {
          Optional<String> text = knowledge.find(key, LANG);
          if (text.isEmpty()) {
            continue;
          }
          hit = true;
          if (!seen.contains(key.value())) {
            seen.add(key.value());
            own.add(text.get().replace("{", "").replace("}", ""));
          }
          break;
        }
        if (!hit) {
          chain.forEach(k -> missed.add(k.value()));
        }
      }
      found += own.size();
      byPalace.add(own);
    }
    if (found == 0) {
      // the gap to write: knowledge key ids only, never the question or birth data
      metrics.noMaterial(topic.name());
      LOG.warn("qa no material topic={} missed_keys={}", topic, missed);
    }
    // per year, the snippet of each hit (a text already used for an earlier year is not repeated)
    List<List<String>> byYear = new ArrayList<>();
    for (YearFact y : ctx.years()) {
      List<String> own = new ArrayList<>();
      for (YearSource src : yearSources(y)) {
        if (seen.contains(src.key().value())) {
          continue;
        }
        Optional<String> text = knowledge.find(src.key(), LANG);
        if (text.isPresent()) {
          seen.add(src.key().value());
          own.add(text.get().replace("{", "").replace("}", ""));
        }
      }
      found += own.size();
      byYear.add(own);
    }
    AnswerLimits limits = kind == PromptKind.PAID ? AnswerLimits.PAID : AnswerLimits.FREE;
    Optional<String> composed = ExtractiveAnswer.compose(topic, ctx, byPalace, byYear, limits);
    if (composed.isEmpty()) {
      return null;
    }
    FilterResult filtered =
        AnswerFilter.check(composed.get(), limits, ctx.askedYears(), verdictWords(ctx));
    if (filtered instanceof FilterResult.Reject reject) {
      LOG.info("qa extractive answer rejected topic={} rule={}", topic, reject.rule());
      return null;
    }
    return new Extractive(((FilterResult.Pass) filtered).cleaned(), found > 0);
  }

  /** A knowledge text that explains a year: its key and the chart fact it is about. */
  private record YearSource(KnowledgeKey key, String fact) {}

  /**
   * The texts behind a year, in order: each yearly Tứ Hóa on the topic's palaces ({@code
   * tuvi:palace=P:tuhoa=M}), then each star of the verdict's reasons ({@code tuvi:star=S}).
   */
  private static List<YearSource> yearSources(YearFact y) {
    List<YearSource> out = new ArrayList<>();
    for (YearFact.Hit hit : y.hits()) {
      if (hit.key() != null) {
        out.add(new YearSource(hit.key(), hit.text()));
      }
    }
    if (y.verdict() != null) {
      for (YearlyVerdict.Reason r : y.verdict().reasons()) {
        if (!r.star().isEmpty()) {
          out.add(new YearSource(KnowledgeKey.star(r.star()), r.factVi()));
        }
      }
    }
    return out;
  }

  /** The level word of each asked year's verdict, for the filter. */
  private static Map<Integer, String> verdictWords(QaContext ctx) {
    Map<Integer, String> out = new LinkedHashMap<>();
    for (YearFact y : ctx.years()) {
      if (y.verdict() != null) {
        out.put(y.year(), y.verdict().level().wordVi());
      }
    }
    return out;
  }

  /**
   * Each verdict in the knowledge base's words: the outcome frame {@code
   * verdict_<topic>_<level>_<situation>}, else {@code verdict_<topic>_<level>}, each reason its
   * fact plus the frame {@code verdict_reason_<code>}. Without a served frame the computed wording
   * stays (topic and level word, the bare fact).
   */
  private QaContext worded(QaContext ctx, QaTopic topic) {
    if (ctx.years().stream().allMatch(y -> y.verdict() == null)) {
      return ctx;
    }
    List<YearFact> years = new ArrayList<>();
    for (YearFact y : ctx.years()) {
      if (y.verdict() == null) {
        years.add(y);
        continue;
      }
      YearlyVerdict.Verdict v = y.verdict();
      String generic = "verdict_" + topic.name().toLowerCase(Locale.ROOT) + "_" + v.level().wire();
      Optional<String> situated =
          v.situation().isEmpty() ? Optional.empty() : frameText(generic + "_" + v.situation());
      String outcome =
          situated.or(() -> frameText(generic)).map(QaService::clause).orElse(y.outcomeVi());
      List<String> reasons = new ArrayList<>();
      for (YearlyVerdict.Reason r : v.reasons()) {
        reasons.add(
            frameText("verdict_reason_" + r.code())
                .map(t -> r.factVi() + " – " + clause(t))
                .orElse(r.factVi()));
      }
      years.add(y.withWording(outcome, reasons));
    }
    return new QaContext(
        ctx.lookupChains(),
        ctx.facts(),
        years,
        ctx.currentYear(),
        ctx.timing(),
        ctx.palaceChains(),
        ctx.askedYears());
  }

  /** A frame's text, if one is served (drafts only with the preview switch). */
  private Optional<String> frameText(String id) {
    return knowledge.find(new KnowledgeKey("tuvi:frame=" + id), LANG).map(String::strip);
  }

  /** A frame sentence as a clause: no final full stop, first letter lower case. */
  private static String clause(String sentence) {
    String s = sentence.endsWith(".") ? sentence.substring(0, sentence.length() - 1) : sentence;
    return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
  }

  /**
   * Timing intent of a question and the yearly flow layer of each year it needs, by calendar year
   * in order (one daily call per year, at most {@value TimingIntent#MAX_TARGET_YEARS}).
   */
  private record Timing(TimingIntent intent, int currentYear, Map<Integer, FlowLayer> layers) {}

  /**
   * Each named year (any topic) reads that year's flow layer (1 July always lies in its lunar year;
   * this year reads today's); VanNam without one reads today's; anything else needs no daily call.
   */
  private Timing timing(QaTopic topic, Birth birth, String sanitized) {
    LocalDate today = clock.instant().atZone(VN).toLocalDate();
    TimingIntent intent = TimingIntent.detect(sanitized, today.getYear());
    List<Integer> years =
        intent.asksYears()
            ? intent.targetYears()
            : topic == QaTopic.VanNam ? List.of(today.getYear()) : List.of();
    Map<Integer, FlowLayer> layers = new LinkedHashMap<>();
    for (int y : years) {
      LocalDate date = y == today.getYear() ? today : LocalDate.of(y, 7, 1);
      layers.put(y, charts.daily(birth, date).facts().yearly());
    }
    return new Timing(intent, today.getYear(), layers);
  }

  private LlmRequest request(Prepared.Job job) {
    List<LlmMessage> messages =
        job.prompt().messages().stream()
            .map(
                m ->
                    new LlmMessage(
                        LlmMessage.Role.valueOf(m.role().toUpperCase(Locale.ROOT)), m.content()))
            .toList();
    LlmTier tier = job.kind() == QaKind.FREE ? LlmTier.FREE_ONLY : LlmTier.ANY;
    return new LlmRequest(messages, job.prompt().maxTokens(), TEMPERATURE, tier);
  }

  private static AnswerLimits limits(Prepared.Job job) {
    if (job.followUp()) {
      return AnswerLimits.FOLLOW_UP;
    }
    return job.kind() == QaKind.PAID ? AnswerLimits.PAID : AnswerLimits.FREE;
  }

  private Refused refusedOutcome(UUID id, RefusalReason reason, QaTopic topic) {
    return new Refused(id, reason, frames.forRefusal(reason, topic), disclaimer());
  }

  private String disclaimer() {
    return frames.disclaimer();
  }

  private static int followUpsLeft(QaReading r, int followUps) {
    if (r.kind() != QaKind.PAID || r.status() != QaStatus.ANSWERED || r.extractive()) {
      return 0;
    }
    return Math.max(0, MAX_FOLLOW_UPS - followUps);
  }

  /** A stored answer as the user is told it again: an extractive one carries its note. */
  private Answered storedAnswer(QaReading r, int seq, String text, int followUpsLeft) {
    return r.extractive()
        ? new Answered(r.id(), seq, text, disclaimer(), 0, r.answerSource(), note(r.answerSource()))
        : new Answered(r.id(), seq, text, disclaimer(), followUpsLeft);
  }

  /** The note under a knowledge-base answer: chart facts only, or compiled from the tư liệu. */
  private String note(AnswerSource source) {
    return source == AnswerSource.FACTS ? frames.noMaterial() : frames.extractive();
  }

  /** What the history shows: a delivered knowledge-base answer stays answered after a refund. */
  private static QaStatus shownStatus(QaReading r) {
    return r.extractive() ? QaStatus.ANSWERED : r.status();
  }

  /** The question as the model sees it (cleaned, personal data hidden). */
  private static String sanitize(String question) {
    return QuestionGuard.check(question) instanceof GuardResult.Ok ok
        ? ok.sanitized()
        : PiiScrubber.scrub(QuestionNormalizer.clean(question));
  }

  /** {@code year}: the Vietnam year, since timing answers and relative years depend on it. */
  private String cacheKey(
      String chartHash, QaTopic topic, QaKind kind, String sanitized, int year) {
    String material =
        String.join(
            "|",
            chartHash,
            topic.name(),
            kind.name(),
            LANG,
            Long.toString(knowledge.version()),
            Integer.toString(PromptBuilder.PROMPT_VERSION),
            Integer.toString(year),
            QuestionNormalizer.normalize(sanitized));
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(material.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  static Instant vnMidnight(Instant now) {
    return now.atZone(VN).toLocalDate().atStartOfDay(VN).toInstant();
  }

  static String aad(UUID readingId, int seq) {
    return readingId + ":" + seq;
  }

  static String promptAad(UUID readingId, int seq) {
    return readingId + ":" + seq + ":prompt";
  }
}
