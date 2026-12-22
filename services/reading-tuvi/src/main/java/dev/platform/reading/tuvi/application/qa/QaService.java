package dev.platform.reading.tuvi.application.qa;

import dev.platform.llm.application.LlmGateway;
import dev.platform.reading.core.application.qa.FreeQuota;
import dev.platform.reading.core.application.qa.QaAnswerCachePort;
import dev.platform.reading.core.application.qa.QaCapturePort;
import dev.platform.reading.core.application.qa.QaMetricsPort;
import dev.platform.reading.core.application.qa.QaPipeline;
import dev.platform.reading.core.application.qa.QaRegenerationPort.Regeneration;
import dev.platform.reading.core.application.qa.QaRepositoryPort;
import dev.platform.reading.core.application.qa.QaSettings;
import dev.platform.reading.core.application.qa.QaStore;
import dev.platform.reading.core.application.qa.QaTextCipherPort;
import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.application.folk.FolkTexts;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/** Adapts the shared Q&A pipeline to the tử vi HTTP contract. */
public class QaService {
  private final QaPipeline<TuviQaPlugin.ChartContext> pipeline;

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
        metrics,
        QaCapturePort.NONE);
  }

  /** {@code capture}: local eval only ({@link QaCapturePort}). */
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
      QaMetricsPort metrics,
      QaCapturePort capture) {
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
        metrics,
        capture,
        new FolkTexts(knowledge));
  }

  /** {@code folk}: wording and gate of the folk age omens (age omens Task 5). */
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
      QaMetricsPort metrics,
      QaCapturePort capture,
      FolkTexts folk) {
    var site = new TuviQaPlugin(identity, charts, knowledge, frames, clock, metrics, folk);
    this.pipeline =
        new QaPipeline<>(
            identity, site, gateway, repo, store, cache, cipher, clock, settings, metrics, capture);
  }

  public Prepared prepare(AskCommand command) {
    return prepared(
        pipeline.prepare(
            new dev.platform.reading.core.application.qa.AskCommand(
                command.bearer(),
                command.readingId(),
                command.kind(),
                command.topic().name(),
                command.question(),
                command.lang(),
                command.choice())));
  }

  public Prepared prepareFollowUp(FollowUpCommand command) {
    return prepared(
        pipeline.prepareFollowUp(
            new dev.platform.reading.core.application.qa.FollowUpCommand(
                command.bearer(),
                command.readingId(),
                command.messageId(),
                command.question(),
                TuviQaPlugin.LANG)));
  }

  public QaOutcome generate(Prepared.Job job) {
    return outcome(pipeline.generate(job(job)));
  }

  public QaOutcome rejected(Prepared.Job job) {
    return outcome(pipeline.rejected(job(job)));
  }

  public Regeneration regenerate(UUID readingId, UUID claim) {
    return pipeline.regenerate(readingId, claim);
  }

  public List<ReadingSummary> list(String bearer) {
    return pipeline.list(bearer).stream()
        .map(
            row ->
                new ReadingSummary(
                    row.readingId(),
                    row.kind(),
                    QaTopic.valueOf(row.topicKey()),
                    row.status(),
                    row.createdAt(),
                    row.followUpsLeft(),
                    row.questionPreview(),
                    row.refused(),
                    AskedRelative.of(row.relativeId(), row.relativeLabel(), row.relation())))
        .toList();
  }

  public ReadingDetail get(String bearer, UUID readingId) {
    var row = pipeline.get(bearer, readingId);
    var messages =
        row.messages().stream()
            .map(
                m ->
                    new ReadingDetail.Message(
                        m.seq(),
                        m.question(),
                        m.answer(),
                        m.createdAt(),
                        m.topicKey() == null ? null : QaTopic.valueOf(m.topicKey())))
            .toList();
    return new ReadingDetail(
        row.readingId(),
        row.kind(),
        QaTopic.valueOf(row.topicKey()),
        row.status(),
        row.createdAt(),
        row.retryUntil(),
        row.followUpsLeft(),
        row.notice(),
        row.disclaimer(),
        messages,
        row.answerSource(),
        AskedRelative.of(row.relativeId(), row.relativeLabel(), row.relation()));
  }

  public void deleteAll(String bearer) {
    pipeline.deleteAll(bearer);
  }

  public FreeQuota freeQuota(String bearer) {
    return pipeline.freeQuota(bearer);
  }

  private static Prepared prepared(dev.platform.reading.core.application.qa.Prepared prepared) {
    QaTopic topic = QaTopic.valueOf(prepared.topicKey());
    return switch (prepared) {
      case dev.platform.reading.core.application.qa.Prepared.Immediate result ->
          new Prepared.Immediate(
              result.readingId(),
              result.kind(),
              topic,
              result.followUpsLeft(),
              outcome(result.outcome()));
      case dev.platform.reading.core.application.qa.Prepared.Job job ->
          new Prepared.Job(
              job.readingId(),
              job.kind(),
              topic,
              job.followUpsLeft(),
              job.seq(),
              job.createdAt(),
              job.prompt(),
              job.usedKeys(),
              job.cacheKey(),
              job.fallback(),
              job.modelCanRuleOut());
    };
  }

  private static dev.platform.reading.core.application.qa.Prepared.Job job(Prepared.Job job) {
    return new dev.platform.reading.core.application.qa.Prepared.Job(
        job.readingId(),
        job.kind(),
        job.topic().name(),
        job.followUpsLeft(),
        job.seq(),
        job.createdAt(),
        job.prompt(),
        job.usedKeys(),
        job.cacheKey(),
        job.fallback(),
        job.modelCanRuleOut(),
        TuviQaPlugin.LANG);
  }

  private static QaOutcome outcome(dev.platform.reading.core.application.qa.QaOutcome result) {
    return switch (result) {
      case dev.platform.reading.core.application.qa.QaOutcome.Answered a ->
          new QaOutcome.Answered(
              a.readingId(),
              a.seq(),
              a.text(),
              a.disclaimer(),
              a.followUpsLeft(),
              a.source(),
              a.note());
      case dev.platform.reading.core.application.qa.QaOutcome.Refused r ->
          new QaOutcome.Refused(r.readingId(), r.reason(), r.text(), r.disclaimer());
      case dev.platform.reading.core.application.qa.QaOutcome.Queued q ->
          new QaOutcome.Queued(q.readingId(), q.retryUntil(), q.text());
      case dev.platform.reading.core.application.qa.QaOutcome.Busy b ->
          new QaOutcome.Busy(b.text(), b.reason().wire());
      case dev.platform.reading.core.application.qa.QaOutcome.NeedsChoice n ->
          new QaOutcome.NeedsChoice(
              n.kind(),
              n.relation(),
              n.options().stream()
                  .map(o -> new QaOutcome.NeedsChoice.Option(o.id(), o.label()))
                  .toList(),
              QaFrames.fill(n.text(), n.relation(), n.options()));
    };
  }
}
