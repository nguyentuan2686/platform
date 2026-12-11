package dev.platform.reading.core.application.qa.admin;

import dev.platform.reading.core.application.qa.admin.QaDashboardPort.LlmMetric;
import dev.platform.reading.core.application.qa.admin.QaDashboardPort.Metric;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.VnDays;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The owner's Q&A dashboard: question, follow-up and answer windows over Vietnam days, what is
 * still unanswered, kinds and topics of the last 30 days, model latency of the last 7, LLM usage
 * and cost, 30-day series and the newest readings (never their text).
 */
public class QaDashboardUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(QaDashboardUseCase.class);

  public static final int RECENT = 10;
  public static final List<String> KINDS = List.of("paid", "free", "admin");

  private final QaDashboardPort port;
  private final Clock clock;

  public QaDashboardUseCase(QaDashboardPort port, Clock clock) {
    this.port = port;
    this.clock = clock;
  }

  public QaDashboard dashboard(String admin) {
    LocalDate today = VnDays.today(clock);
    Instant since = VnDays.historyStart(today);
    Instant d30 = VnDays.start(VnDays.d30Start(today));
    Instant d7 = VnDays.start(today.minusDays(6));
    Map<Metric, DailyCounts> m = new EnumMap<>(Metric.class);
    for (Metric metric : Metric.values()) {
      m.put(metric, port.daily(metric, since));
    }
    LocalDate llmSince = today.minusDays(VnDays.HISTORY_DAYS - 1L);
    DailyCounts requests = port.llmDaily(LlmMetric.REQUESTS, llmSince);
    DailyCounts cost = port.llmDaily(LlmMetric.COST_MICRO_USD, llmSince);
    Map<String, Long> status = port.byStatus();
    Map<String, Long> rawKinds = port.byKindSince(d30);
    Map<String, Long> kinds = new LinkedHashMap<>();
    for (String k : KINDS) {
      kinds.put(k, rawKinds.getOrDefault(k, 0L));
    }
    long[] latency = port.latencySince(d7);
    QaDashboard dashboard =
        new QaDashboard(
            m.get(Metric.QUESTIONS).window(today),
            m.get(Metric.FOLLOW_UPS).window(today),
            m.get(Metric.ANSWERED).window(today),
            new QaDashboard.Unanswered(
                status.getOrDefault("PENDING", 0L),
                status.getOrDefault("RETRYING", 0L),
                status.getOrDefault("FAILED", 0L),
                status.getOrDefault("REFUND_PENDING", 0L),
                port.refusedSince(d30)),
            kinds,
            port.byTopicSince(d30),
            new QaDashboard.Latency(latency[0], latency[1]),
            new QaDashboard.Llm(
                requests.window(today),
                cost.window(today),
                port.llmByProviderSince(VnDays.d30Start(today))),
            new QaDashboard.Series(
                m.get(Metric.QUESTIONS).series(today),
                m.get(Metric.ANSWERED).series(today),
                m.get(Metric.NOT_ANSWERED).series(today),
                cost.series(today)),
            port.recent(RECENT));
    LOG.info("qa admin dashboard admin={}", admin);
    return dashboard;
  }
}
