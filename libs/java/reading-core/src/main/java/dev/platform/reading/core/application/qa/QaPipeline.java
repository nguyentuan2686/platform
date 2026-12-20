package dev.platform.reading.core.application.qa;

import dev.platform.llm.application.LlmGateway;
import dev.platform.llm.domain.AllProvidersExhaustedException;
import dev.platform.llm.domain.LlmCompletion;
import dev.platform.llm.domain.LlmMessage;
import dev.platform.llm.domain.LlmRequest;
import dev.platform.llm.domain.LlmTier;
import dev.platform.reading.core.application.qa.QaOutcome.Answered;
import dev.platform.reading.core.application.qa.QaOutcome.Busy;
import dev.platform.reading.core.application.qa.QaOutcome.NeedsChoice;
import dev.platform.reading.core.application.qa.QaOutcome.Queued;
import dev.platform.reading.core.application.qa.QaOutcome.Refused;
import dev.platform.reading.core.application.qa.QaRegenerationPort.Regeneration;
import dev.platform.reading.core.application.qa.QaRepositoryPort.NewMessage;
import dev.platform.reading.core.application.qa.QaRepositoryPort.StoredMessage;
import dev.platform.reading.core.application.site.QaSitePlugin;
import dev.platform.reading.core.application.site.QaSitePlugin.Context;
import dev.platform.reading.core.application.site.QaSitePlugin.Decline;
import dev.platform.reading.core.application.site.QaSitePlugin.Frame;
import dev.platform.reading.core.application.site.QaSitePlugin.PromptData;
import dev.platform.reading.core.application.site.QaSitePlugin.Scope;
import dev.platform.reading.core.application.site.QaSitePlugin.Subject;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.GuardResult;
import dev.platform.reading.core.domain.qa.PiiScrubber;
import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.core.domain.qa.QuestionPreview;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.core.domain.qa.Turn;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Durable preparation, credit accounting, and model generation shared by reading sites. */
public final class QaPipeline<C> implements QaRegenerationPort {
  private static final Logger LOG = LoggerFactory.getLogger(QaPipeline.class);
  private static final int MAX_FOLLOW_UPS = 2;

  /** 409 reason: a free chat is read on the caller's own chart only. */
  static final String FREE_SELF_ONLY = "free_self_only";

  /**
   * Refused questions a subject may store per VN day. Refusals cost no model call, but each one is
   * a row: past this a spammer gets the busy frame and nothing is written.
   */
  public static final int MAX_REFUSED_PER_DAY = 30;

  private static final double TEMPERATURE = 0.6;
  private static final Duration FIRST_RETRY = RetryBackoff.next(1);
  private static final int HISTORY_LIMIT = 50;

  private final IdentityPort identity;
  private final QaSitePlugin<C> site;
  private final LlmGateway gateway;
  private final QaRepositoryPort repo;
  private final QaStore store;
  private final QaAnswerCachePort cache;
  private final QaTextCipherPort cipher;
  private final Clock clock;
  private final QaSettings settings;
  private final QaMetricsPort metrics;
  private final QaCapturePort capture;

  public QaPipeline(
      IdentityPort identity,
      QaSitePlugin<C> site,
      LlmGateway gateway,
      QaRepositoryPort repo,
      QaStore store,
      QaAnswerCachePort cache,
      QaTextCipherPort cipher,
      Clock clock,
      QaSettings settings,
      QaMetricsPort metrics) {
    this(
        identity,
        site,
        gateway,
        repo,
        store,
        cache,
        cipher,
        clock,
        settings,
        metrics,
        QaCapturePort.NONE);
  }

  /** {@code capture}: local evaluation only ({@link QaCapturePort}). */
  public QaPipeline(
      IdentityPort identity,
      QaSitePlugin<C> site,
      LlmGateway gateway,
      QaRepositoryPort repo,
      QaStore store,
      QaAnswerCachePort cache,
      QaTextCipherPort cipher,
      Clock clock,
      QaSettings settings,
      QaMetricsPort metrics,
      QaCapturePort capture) {
    this.capture = capture;
    this.identity = identity;
    this.site = site;
    this.gateway = gateway;
    this.repo = repo;
    this.store = store;
    this.cache = cache;
    this.cipher = cipher;
    this.clock = clock;
    this.settings = settings;
    this.metrics = metrics;
  }

  // ---------------------------------------------------------------- new questions

  /**
   * Validation, identity, replay, guard, profile, chart, insert and, for PAID, the charge. A
   * returned {@link Prepared.Job} is stored (and charged when PAID) and must be passed to {@link
   * #generate} or {@link #rejected}.
   */
  public Prepared prepare(AskCommand cmd) {
    if (!site.supportsLanguage(cmd.lang())) {
      throw new QaInvalidRequestException("lang");
    }
    if (!site.supportsTopic(cmd.topicKey())) {
      throw new QaInvalidRequestException("topic");
    }
    GuardResult guard = site.guard(cmd.question(), cmd.lang());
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
    if (cmd.kind() == QaKind.FREE && cmd.choice().relativeId() != null) {
      // a relative's chart is read only on a family pass (PAID): never a free chat
      throw new QaConflictException(FREE_SELF_ONLY);
    }
    String question = site.cleanQuestion(cmd.question());
    if (guard instanceof GuardResult.Refused refused) {
      metrics.scope("out_of_scope");
      return refuse(cmd, subject, question, refused.reason());
    }
    String sanitized = PiiScrubber.scrub(((GuardResult.Ok) guard).sanitized());
    // decided before the profile, the chart or any model call; a refusal or redirect is never
    // charged and never counted as a free chat
    Scope scope = site.scope(sanitized, cmd.lang());
    metrics.scope(scope.metric());
    if (scope.refusal() != null) {
      return refuse(cmd, subject, question, scope.refusal());
    }
    // the topic the question is answered under (the chip, or the area the question names); one
    // question is still one question: the same single charge or free chat
    String topic = answeredTopic(cmd.topicKey(), sanitized, cmd.lang());
    Context<C> chart;
    try {
      chart = site.prepare(cmd.bearer(), topic, sanitized, cmd.lang(), cmd.choice());
    } catch (SubjectChoiceException e) {
      // whose chart is not settled yet: nothing is stored, charged or counted
      return needsChoice(cmd.readingId(), cmd.kind(), topic, 0, e, cmd.lang());
    } catch (SubjectRefusedException e) {
      // refused once the site knows whose question it is (stored refused, never charged)
      return refuse(cmd, subject, question, e.reason());
    }
    Subject asked = chart.subject();
    if (cmd.kind() == QaKind.FREE && !asked.self()) {
      // a relative the site detected in a free chat: offered as the family pass (or the caller's
      // own chart), never a free answer and never a 409 (an explicit relative id was refused above)
      return needsChoice(
          cmd.readingId(),
          cmd.kind(),
          topic,
          0,
          new SubjectChoiceException(
              NeedsChoice.NEED_FAMILY_PASS,
              asked.relation(),
              List.of(new NeedsChoice.Option(asked.relativeId(), asked.label()))),
          cmd.lang());
    }

    Instant now = clock.instant();
    UUID id = cmd.readingId();
    PromptData built =
        site.prompt(chart, topic, sanitized, List.of(), cmd.kind(), false, cmd.lang());
    String cacheKey =
        cacheKey(
            chart.chartHash(), topic, cmd.kind(), sanitized, chart.cacheYear(), cmd.lang(), asked);
    String intent = site.intent(sanitized, cmd.lang());
    QaReading reading =
        QaReading.create(
                id,
                subject,
                cmd.kind(),
                topic,
                cmd.lang(),
                chart.chartHash(),
                QaStatus.PENDING,
                null,
                now)
            .withRelative(asked.relativeId(), asked.label(), asked.relation());
    NewMessage first =
        new NewMessage(
            0,
            id,
            cipher.encrypt(aad(id, 0), question),
            cipher.encrypt(promptAad(id, 0), PromptCodec.encode(built.prompt())));
    int followUps = maxFollowUps(cmd.kind());

    if (cmd.kind() == QaKind.FREE) {
      QaStore.FreeInsert inserted = store.insertFree(reading, first, settings, quotaMidnight(now));
      if (inserted == QaStore.FreeInsert.BUSY || inserted == QaStore.FreeInsert.MODEL_LIMIT) {
        LOG.info(
            "qa free {} reached reading_id={}",
            inserted == QaStore.FreeInsert.BUSY ? "global cap" : "model call limit",
            id);
        return new Prepared.Immediate(
            id,
            cmd.kind(),
            topic,
            0,
            new Busy(site.frame(Frame.BUSY, cmd.lang()), Busy.Reason.LIMIT));
      }
      if (inserted == QaStore.FreeInsert.DUPLICATE) {
        throw new QaConflictException("reading_in_progress");
      }
    } else {
      if (!store.insert(reading, first)) {
        throw new QaConflictException("reading_in_progress");
      }
      charge(subject, id, topic, asked.relativeId());
    }
    // the matched intent id only, never the question
    metrics.intent(intent);
    LOG.info(
        "qa reading accepted reading_id={} kind={} topic={} chip={} intent={} scope={}"
            + " status=PENDING",
        id,
        cmd.kind(),
        topic,
        cmd.topicKey(),
        intent,
        scope.metric());
    return new Prepared.Job(
        id,
        cmd.kind(),
        topic,
        followUps,
        0,
        now,
        built.prompt(),
        built.usedKeys(),
        cacheKey,
        built.fallback(),
        scope.modelCanRuleOut(),
        cmd.lang());
  }

  /** The site's answered topic; the chip when the site names none or an unsupported one. */
  private String answeredTopic(String chip, String sanitized, String lang) {
    String topic = site.answeredTopic(chip, sanitized, lang);
    return topic != null && site.supportsTopic(topic) ? topic : chip;
  }

  /** Follow-ups a reading of this kind takes once answered by a model. */
  private int maxFollowUps(QaKind kind) {
    return kind == QaKind.PAID || site.freeFollowUps() ? MAX_FOLLOW_UPS : 0;
  }

  /**
   * The caller must choose whose chart first: the site's frame for {@code e}'s kind, nothing
   * stored.
   */
  private Prepared needsChoice(
      UUID id,
      QaKind kind,
      String topic,
      int followUpsLeft,
      SubjectChoiceException e,
      String lang) {
    Frame frame =
        switch (e.kind()) {
          case NeedsChoice.NEED_RELATIVE -> Frame.NEED_RELATIVE;
          case NeedsChoice.CHOOSE_RELATIVE -> Frame.CHOOSE_RELATIVE;
          default -> Frame.NEED_FAMILY_PASS;
        };
    LOG.info("qa subject choice needed reading_id={} kind={}", id, e.kind());
    return new Prepared.Immediate(
        id,
        kind,
        topic,
        followUpsLeft,
        new NeedsChoice(e.kind(), e.relation(), e.options(), site.frame(frame, lang)));
  }

  /** {@code relativeId}: the relative the question is read for (family pass), null: the caller. */
  private void charge(IdentitySubject subject, UUID id, String topic, UUID relativeId) {
    ConsumeOutcome outcome;
    try {
      // the caller's own chart keeps the original call: a port without relatives never sees one
      outcome =
          relativeId == null
              ? identity.consume(subject.id(), id, topic)
              : identity.consume(subject.id(), id, topic, relativeId);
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
    String topic = r.topicKey();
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
          case REFUSED ->
              refusedOutcome(r.id(), RefusalReason.valueOf(r.refusalReason()), topic, r.lang());
          case RETRYING, REFUND_PENDING ->
              new Queued(r.id(), r.retryUntil(), site.frame(Frame.QUEUED, r.lang()));
          case REFUNDED, FAILED -> throw new QaConflictException("reading_refunded");
          case PENDING -> throw new QaConflictException("reading_in_progress");
        };
    return new Prepared.Immediate(r.id(), r.kind(), topic, left, outcome);
  }

  private Prepared refuse(
      AskCommand cmd, IdentitySubject subject, String question, RefusalReason reason) {
    UUID id = cmd.readingId();
    Instant now = clock.instant();
    if (repo.countRefusedSince(subject.id(), quotaMidnight(now)) >= MAX_REFUSED_PER_DAY) {
      LOG.warn("qa refusal cap reached reading_id={} reason={}", id, reason);
      return new Prepared.Immediate(
          id,
          cmd.kind(),
          cmd.topicKey(),
          0,
          new Busy(site.frame(Frame.BUSY, cmd.lang()), Busy.Reason.LIMIT));
    }
    QaReading reading =
        QaReading.create(
            id,
            subject,
            cmd.kind(),
            cmd.topicKey(),
            cmd.lang(),
            "",
            QaStatus.REFUSED,
            reason.name(),
            now);
    if (cmd.choice().relativeId() != null) {
      // a refusal for a picked relative is listed under that relative (Task 6 review)
      Subject picked = site.subject(cmd.bearer(), cmd.choice().relativeId());
      if (picked != null && !picked.self()) {
        reading = reading.withRelative(picked.relativeId(), picked.label(), picked.relation());
      }
    }
    NewMessage first = new NewMessage(0, id, cipher.encrypt(aad(id, 0), question), null);
    if (!store.insert(reading, first)) {
      throw new QaConflictException("reading_in_progress");
    }
    LOG.info(
        "qa question refused reading_id={} kind={} topic={} reason={}",
        id,
        cmd.kind(),
        cmd.topicKey(),
        reason);
    return new Prepared.Immediate(
        id, cmd.kind(), cmd.topicKey(), 0, refusedOutcome(id, reason, cmd.topicKey(), cmd.lang()));
  }

  // ---------------------------------------------------------------- follow-ups

  /**
   * A follow-up on the caller's own answered PAID reading (never calls identity's credits) or, when
   * the site allows it, FREE reading (each one uses a free chat of the day, under the same limits
   * as a new free chat).
   */
  public Prepared prepareFollowUp(FollowUpCommand cmd) {
    if (!site.supportsLanguage(cmd.lang())) {
      throw new QaInvalidRequestException("lang");
    }
    GuardResult guard = site.guard(cmd.question(), cmd.lang());
    if (guard instanceof GuardResult.Invalid invalid) {
      throw new QaInvalidRequestException(invalid.field());
    }
    IdentitySubject subject = identity.whoAmI(cmd.bearer());
    QaReading reading =
        repo.find(cmd.readingId())
            .filter(r -> r.subjectId().equals(subject.id()))
            .orElseThrow(QaNotFoundException::new);
    if (!reading.lang().equals(cmd.lang())) {
      throw new QaInvalidRequestException("lang");
    }
    Optional<StoredMessage> prior = repo.messageByClientId(cmd.messageId());
    if (prior.isPresent()) {
      return replayMessage(reading, prior.get());
    }
    // an extractive answer is refunded (or not counted) and offers no follow-ups
    boolean freeChat = reading.kind() == QaKind.FREE && site.freeFollowUps();
    if ((reading.kind() != QaKind.PAID && !freeChat)
        || reading.status() != QaStatus.ANSWERED
        || reading.extractive()) {
      throw new QaConflictException("reading_not_answered");
    }
    int used = repo.countFollowUps(reading.id());
    if (used >= MAX_FOLLOW_UPS) {
      throw new QaConflictException("follow_ups_exhausted");
    }
    // a follow-up that clearly names another area ("thế sức khỏe năm sau") is read under that
    // topic: palaces, flow and verdict of the area asked, so the filter checks the verdict the
    // prompt gives; one naming none keeps the reading's topic (local test 2026-12-08)
    String topic = reading.topicKey();
    if (guard instanceof GuardResult.Refused refused) {
      LOG.info("qa follow-up refused reading_id={} reason={}", reading.id(), refused.reason());
      return new Prepared.Immediate(
          reading.id(),
          reading.kind(),
          topic,
          MAX_FOLLOW_UPS - used,
          refusedOutcome(reading.id(), refused.reason(), topic, reading.lang()));
    }
    String sanitized = PiiScrubber.scrub(((GuardResult.Ok) guard).sanitized());
    // the same scope decision as a new question: a greeting, a complaint or an off-topic line is
    // answered with the refusal text and never uses one of the thread's follow-ups or a free chat
    // (chat 2026-12-11: each complaint used a follow-up and got the same reading again)
    RefusalReason ruledOut = site.scope(sanitized, reading.lang()).refusal();
    if (ruledOut != null) {
      LOG.info("qa follow-up refused reading_id={} reason={}", reading.id(), ruledOut);
      return new Prepared.Immediate(
          reading.id(),
          reading.kind(),
          topic,
          MAX_FOLLOW_UPS - used,
          refusedOutcome(reading.id(), ruledOut, topic, reading.lang()));
    }
    String question = site.cleanQuestion(cmd.question());
    topic = followUpTopic(reading, sanitized);
    // a follow-up stays on the reading's subject (no detection: "mẹ em" in a follow-up on a son's
    // reading still reads the son)
    Context<C> chart;
    try {
      chart =
          site.prepare(
              cmd.bearer(),
              topic,
              sanitized,
              reading.lang(),
              SubjectChoice.of(reading.relativeId()));
    } catch (SubjectChoiceException e) {
      return needsChoice(
          reading.id(), reading.kind(), topic, MAX_FOLLOW_UPS - used, e, reading.lang());
    } catch (SubjectRefusedException e) {
      // as a scope refusal: answered with the refusal text, never uses a follow-up
      LOG.info("qa follow-up refused reading_id={} reason={}", reading.id(), e.reason());
      return new Prepared.Immediate(
          reading.id(),
          reading.kind(),
          topic,
          MAX_FOLLOW_UPS - used,
          refusedOutcome(reading.id(), e.reason(), topic, reading.lang()));
    }

    Instant now = clock.instant();
    UUID id = reading.id();
    QaStore.FollowUpSlot slot =
        store.reserveFollowUp(
            id,
            subject.id(),
            cmd.messageId(),
            seq ->
                new NewMessage(seq, cmd.messageId(), cipher.encrypt(aad(id, seq), question), null),
            now,
            freeChat ? settings : null,
            quotaMidnight(now));
    return switch (slot) {
      case QaStore.FollowUpSlot.Replay replay -> replayMessage(reading, replay.message());
      case QaStore.FollowUpSlot.Busy busy -> {
        LOG.info("qa free follow-up limit reached reading_id={}", id);
        yield new Prepared.Immediate(
            id,
            reading.kind(),
            topic,
            MAX_FOLLOW_UPS - used,
            new Busy(site.frame(Frame.BUSY, reading.lang()), Busy.Reason.LIMIT));
      }
      case QaStore.FollowUpSlot.Reserved reserved -> {
        List<Turn> history = new ArrayList<>();
        for (StoredMessage m : reserved.earlier()) {
          if (m.answerEnc() != null) {
            history.add(
                new Turn(
                    sanitize(cipher.decrypt(aad(id, m.seq()), m.questionEnc()), reading.lang()),
                    cipher.decrypt(aad(id, m.seq()), m.answerEnc())));
          }
        }
        PromptData built =
            site.prompt(chart, topic, sanitized, history, reading.kind(), true, reading.lang());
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
            null,
            reading.lang());
      }
    };
  }

  /**
   * The topic a follow-up is read under: the reading's topic, moved by each earlier answered
   * follow-up that named another area, then by this question. "Kể thêm đi" after a switch to health
   * stays on health.
   */
  private String followUpTopic(QaReading reading, String sanitized) {
    String topic = reading.topicKey();
    List<StoredMessage> earlier = new ArrayList<>(repo.messages(reading.id()));
    earlier.sort(java.util.Comparator.comparingInt(StoredMessage::seq));
    for (StoredMessage m : earlier) {
      if (m.seq() > 0 && m.answerEnc() != null) {
        String asked =
            sanitize(cipher.decrypt(aad(reading.id(), m.seq()), m.questionEnc()), reading.lang());
        topic = answeredTopic(topic, asked, reading.lang());
      }
    }
    return answeredTopic(topic, sanitized, reading.lang());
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
        reading.topicKey(),
        left,
        new Answered(
            reading.id(),
            m.seq(),
            cipher.decrypt(aad(reading.id(), m.seq()), m.answerEnc()),
            disclaimer(reading.lang()),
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
      capture.capture(job.readingId(), job.seq(), job.prompt(), cached.get(), "cache");
      return answered(job, cached.get(), "cache", List.of(), false);
    }
    Attempt attempt = attempt(job);
    if (!(attempt instanceof Attempt.Failed f) || f.modelCalled()) {
      // counted by the free abuse limit and the global cap, whatever the user is shown
      repo.markModelCalled(job.readingId());
      if (job.followUp() && job.kind() == QaKind.FREE) {
        // a free follow-up's message is deleted when it fails or is declined: its call stays
        repo.recordFreeFollowUpCall(job.readingId(), clock.instant());
      }
    }
    return switch (attempt) {
      case Attempt.Text text -> answered(job, text.text(), text.provider(), job.usedKeys(), true);
      case Attempt.Declined declined -> declined(job, declined);
      case Attempt.Failed failed ->
          fallbackFits(job)
              ? fallbackAnswer(job, failed.code(), null)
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
    boolean ruledOut = d.reason() == RefusalReason.OFF_TOPIC && job.modelCanRuleOut();
    if (!ruledOut && fallbackFits(job)) {
      return fallbackAnswer(job, "declined:" + d.reason(), d.provider());
    }
    return sentinelRefusal(job, d.reason(), d.provider());
  }

  /**
   * A first question with a filtered knowledge-base answer at hand. One without any snippet (chart
   * facts only) serves a free chat; a paid question waits for a model instead (the retry path).
   */
  private static boolean fallbackFits(Prepared.Job job) {
    return !job.followUp()
        && job.fallback() != null
        && (job.fallback().source() != AnswerSource.FACTS || job.kind() == QaKind.FREE);
  }

  /**
   * Stores the answer compiled from the knowledge base ({@code ANSWERED}, source extractive): a
   * free chat is not counted, a paid credit is refunded (as for a model refusal), no follow-ups.
   * Logged with the reason code and the provider that declined (if any), never text.
   */
  private QaOutcome fallbackAnswer(Prepared.Job job, String code, String declinedBy) {
    UUID id = job.readingId();
    // no snippet at all: the chart facts only, kept apart so the note stays right on replay
    AnswerSource source = job.fallback().source();
    if (!store.answer(
        id,
        0,
        cipher.encrypt(aad(id, 0), job.fallback().text()),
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
        job.topicKey(),
        source.wire(),
        source.wire(),
        code,
        declinedBy == null ? "none" : declinedBy);
    if (job.kind() == QaKind.PAID) {
      refundAfterOutcome(id);
    }
    return new Answered(
        id, 0, job.fallback().text(), disclaimer(job.lang()), 0, source, note(source, job.lang()));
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
    capture.capture(job.readingId(), job.seq(), job.prompt(), null, null);
    for (int attempt = 0; attempt < 2; attempt++) {
      LlmCompletion completion;
      try {
        completion = gateway.complete(request);
      } catch (AllProvidersExhaustedException e) {
        gateway.recordAnswer("none", "all_providers_exhausted");
        return new Attempt.Failed("all_providers_exhausted", called);
      }
      called = true;
      capture.capture(
          job.readingId(), job.seq(), job.prompt(), completion.text(), completion.provider());
      Optional<Decline> sentinel = site.sentinel(completion.text(), job.lang());
      if (sentinel.isPresent()) {
        Decline decline = sentinel.get();
        gateway.recordAnswer(completion.provider(), decline.metric());
        return new Attempt.Declined(decline.reason(), completion.provider());
      }
      // the years the question named must each be answered (else a reject, retried once)
      FilterResult filtered = site.filter(completion.text(), job.prompt(), limits(job), job.lang());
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

  /**
   * One more model attempt for a {@code RETRYING} reading, from its stored encrypted prompt (no
   * bearer, birth data or chart call needed). The answer is stored only while the job still holds
   * {@code claim}. Never charges or refunds.
   */
  @Override
  public Regeneration regenerate(UUID readingId, UUID claim) {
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
    int followUps = maxFollowUps(r.kind());
    Prepared.Job job =
        new Prepared.Job(
            readingId,
            r.kind(),
            r.topicKey(),
            followUps,
            0,
            r.createdAt(),
            prompt,
            List.of(),
            null,
            r.lang());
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
        job.topicKey(),
        job.seq(),
        provider);
    return new Answered(id, job.seq(), text, disclaimer(job.lang()), job.followUpsLeft());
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
      return refusedOutcome(id, reason, job.topicKey(), job.lang());
    }
    if (!repo.markRefused(id, reason)) {
      skipped(id, "REFUSED");
      return settled(job);
    }
    if (job.kind() == QaKind.PAID) {
      refundAfterOutcome(id);
    }
    return refusedOutcome(id, reason, job.topicKey(), job.lang());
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
      // every attempt only said the thread again: say so, not "ask again" (prod 2026-12-11)
      return "filter:repeat".equals(code)
          ? new Busy(site.frame(Frame.REPEAT, job.lang()), Busy.Reason.RETRY)
          : retry(job.lang());
    }
    if (job.kind() == QaKind.PAID) {
      Instant until = job.createdAt().plus(settings.retryWindow());
      if (!repo.markRetrying(id, 1, clock.instant().plus(FIRST_RETRY), until, code)) {
        skipped(id, "RETRYING");
        return settled(job);
      }
      LOG.info("qa queued reading_id={} status=RETRYING error={}", id, code);
      return new Queued(id, until, site.frame(Frame.QUEUED, job.lang()));
    }
    if (!repo.markFailed(id, code)) {
      skipped(id, "FAILED");
      return settled(job);
    }
    LOG.info("qa free chat failed reading_id={} status=FAILED error={}", id, code);
    return retry(job.lang());
  }

  /** This question was not answered and nothing was counted: ask again (never the daily limit). */
  private Busy retry(String lang) {
    return new Busy(site.frame(Frame.RETRY, lang), Busy.Reason.RETRY);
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
      return retry(job.lang());
    }
    QaReading r = reading.get();
    return switch (r.status()) {
      case REFUSED ->
          refusedOutcome(id, RefusalReason.valueOf(r.refusalReason()), r.topicKey(), r.lang());
      case RETRYING, REFUND_PENDING, PENDING ->
          new Queued(id, r.retryUntil(), site.frame(Frame.QUEUED, r.lang()));
      default -> retry(job.lang());
    };
  }

  // ---------------------------------------------------------------- history

  public List<ReadingSummary> list(String bearer) {
    IdentitySubject subject = identity.whoAmI(bearer);
    return repo.listBySubject(subject.id(), HISTORY_LIMIT).stream()
        .map(
            l -> {
              QaStatus status = shownStatus(l.reading());
              return new ReadingSummary(
                  l.reading().id(),
                  l.reading().kind(),
                  l.reading().topicKey(),
                  status,
                  l.reading().createdAt(),
                  followUpsLeft(l.reading(), l.followUps()),
                  preview(l),
                  status == QaStatus.REFUSED,
                  l.reading().relativeId(),
                  l.reading().relativeLabel(),
                  l.reading().relation());
            })
        .toList();
  }

  /** The start of the first question, for its owner's list only (never logged). */
  private String preview(QaRepositoryPort.Listed l) {
    if (l.firstQuestionEnc() == null) {
      return "";
    }
    return QuestionPreview.of(cipher.decrypt(aad(l.reading().id(), 0), l.firstQuestionEnc()));
  }

  /** Another subject's reading is reported as not found. */
  public ReadingDetail get(String bearer, UUID readingId) {
    IdentitySubject subject = identity.whoAmI(bearer);
    QaReading r =
        repo.find(readingId)
            .filter(x -> x.subjectId().equals(subject.id()))
            .orElseThrow(QaNotFoundException::new);
    List<StoredMessage> stored = new ArrayList<>(repo.messages(r.id()));
    stored.sort(java.util.Comparator.comparingInt(StoredMessage::seq));
    List<ReadingDetail.Message> messages = new ArrayList<>();
    // each follow-up is read under the topic it was asked under: moved by each earlier answered
    // follow-up that named another area, then by its own question (as followUpTopic)
    String running = r.topicKey();
    for (StoredMessage m : stored) {
      String aad = aad(r.id(), m.seq());
      String question = cipher.decrypt(aad, m.questionEnc());
      String topic = r.topicKey();
      if (m.seq() > 0) {
        topic = answeredTopic(running, sanitize(question, r.lang()), r.lang());
        if (m.answerEnc() != null) {
          running = topic;
        }
      }
      messages.add(
          new ReadingDetail.Message(
              m.seq(),
              question,
              m.answerEnc() == null ? null : cipher.decrypt(aad, m.answerEnc()),
              m.createdAt(),
              topic));
    }
    String notice =
        r.extractive()
            ? note(r.answerSource(), r.lang())
            : switch (r.status()) {
              case RETRYING, REFUND_PENDING -> site.frame(Frame.QUEUED, r.lang());
              case REFUNDED -> site.frame(Frame.REFUNDED, r.lang());
              default -> null;
            };
    int followUps = (int) stored.stream().filter(m -> m.seq() > 0).count();
    return new ReadingDetail(
        r.id(),
        r.kind(),
        r.topicKey(),
        shownStatus(r),
        r.createdAt(),
        r.retryUntil(),
        followUpsLeft(r, followUps),
        notice,
        disclaimer(r.lang()),
        List.copyOf(messages),
        r.answerSource(),
        r.relativeId(),
        r.relativeLabel(),
        r.relation());
  }

  public void deleteAll(String bearer) {
    IdentitySubject subject = identity.whoAmI(bearer);
    store.deleteAll(subject.id());
    LOG.info("qa history deleted");
  }

  public FreeQuota freeQuota(String bearer) {
    IdentitySubject subject = identity.whoAmI(bearer);
    Instant since = quotaMidnight(clock.instant());
    // the same limits as a new free chat (QaStore.freeLimits): per subject and per chart, so a
    // fresh
    // guest on a used chart is not shown chats it cannot have
    String chart = site.chartHash(bearer).orElse(null);
    int limit = settings.freeLimit(repo.freeUsedBefore(subject.id(), chart, since));
    int used = repo.countFreeBySubject(subject.id(), since);
    if (chart != null) {
      used = Math.max(used, repo.countFreeByChart(chart, since));
    }
    return new FreeQuota(limit, used, Math.max(0, limit - used));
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

  private Refused refusedOutcome(UUID id, RefusalReason reason, String topic, String lang) {
    return new Refused(id, reason, site.refusal(reason, topic, lang), disclaimer(lang));
  }

  private String disclaimer(String lang) {
    return site.frame(Frame.DISCLAIMER, lang);
  }

  private int followUpsLeft(QaReading r, int followUps) {
    if (maxFollowUps(r.kind()) == 0 || r.status() != QaStatus.ANSWERED || r.extractive()) {
      return 0;
    }
    return Math.max(0, MAX_FOLLOW_UPS - followUps);
  }

  /** A stored answer as the user is told it again: an extractive one carries its note. */
  private Answered storedAnswer(QaReading r, int seq, String text, int followUpsLeft) {
    return r.extractive()
        ? new Answered(
            r.id(),
            seq,
            text,
            disclaimer(r.lang()),
            0,
            r.answerSource(),
            note(r.answerSource(), r.lang()))
        : new Answered(r.id(), seq, text, disclaimer(r.lang()), followUpsLeft);
  }

  /** The note under a knowledge-base answer: chart facts only, or compiled from the tư liệu. */
  private String note(AnswerSource source, String lang) {
    return site.frame(source == AnswerSource.FACTS ? Frame.FACTS : Frame.EXTRACTIVE, lang);
  }

  /** What the history shows: a delivered knowledge-base answer stays answered after a refund. */
  private static QaStatus shownStatus(QaReading r) {
    return r.extractive() ? QaStatus.ANSWERED : r.status();
  }

  /** The question as the model sees it (cleaned, personal data hidden). */
  private String sanitize(String question, String lang) {
    String cleaned =
        site.guard(question, lang) instanceof GuardResult.Ok ok
            ? ok.sanitized()
            : site.cleanQuestion(question);
    return PiiScrubber.scrub(cleaned);
  }

  /**
   * {@code year}: the Vietnam year, since timing answers and relative years depend on it. {@code
   * asked}: the person read for: a relative (id and label, so a renamed relative is not answered
   * under the old name) is never served the caller's own answer on the same chart; the caller's own
   * keys stay as before.
   */
  private String cacheKey(
      String chartHash,
      String topic,
      QaKind kind,
      String sanitized,
      int year,
      String lang,
      Subject asked) {
    String material =
        String.join(
            "|",
            chartHash,
            topic,
            kind.name(),
            lang,
            Long.toString(site.knowledgeVersion()),
            Integer.toString(site.promptVersion()),
            Integer.toString(year),
            site.normalizeForCache(sanitized));
    if (!asked.self()) {
      material = material + "|relative:" + asked.relativeId() + "|label:" + asked.label();
    }
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(material.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private Instant quotaMidnight(Instant now) {
    var zone = site.quotaZone();
    return now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant();
  }

  static String aad(UUID readingId, int seq) {
    return readingId + ":" + seq;
  }

  static String promptAad(UUID readingId, int seq) {
    return readingId + ":" + seq + ":prompt";
  }
}
