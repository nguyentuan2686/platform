package dev.platform.reading.core.application.qa.admin;

import dev.platform.reading.core.application.qa.admin.QaDashboard.ProviderUsage;
import dev.platform.reading.core.application.qa.admin.QaDashboard.RecentReading;
import dev.platform.reading.core.application.qa.admin.QaDashboard.TopicCount;
import dev.platform.starter.stats.DailyCounts;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Read-only aggregates of {@code qa_reading}, {@code qa_message}, {@code llm_usage} and {@code
 * llm_provider_state} for the owner's dashboard. Never reads question or answer text.
 */
public interface QaDashboardPort {

  /** A timestamp metric counted per Vietnam day. */
  enum Metric {
    /** Readings (first questions) by {@code created_at}. */
    QUESTIONS,
    /** Follow-up messages (seq > 0) by {@code created_at}. */
    FOLLOW_UPS,
    /** Messages answered, by {@code answered_at}. */
    ANSWERED,
    /** Readings by {@code created_at} that are not ANSWERED now. */
    NOT_ANSWERED
  }

  /** A column of {@code llm_usage}, summed per (UTC) usage day. */
  enum LlmMetric {
    REQUESTS,
    COST_MICRO_USD
  }

  DailyCounts daily(Metric metric, Instant since);

  /** Per {@code llm_usage.day} (a UTC day, used as is) since {@code since}, and the total. */
  DailyCounts llmDaily(LlmMetric metric, LocalDate since);

  /** Readings now in each status (absent = 0). */
  Map<String, Long> byStatus();

  /** REFUSED readings created since {@code since}. */
  long refusedSince(Instant since);

  /** Readings created since {@code since} by kind: paid, free, admin (absent = 0). */
  Map<String, Long> byKindSince(Instant since);

  /** Readings created since {@code since} per topic, most first. */
  List<TopicCount> byTopicSince(Instant since);

  /** Model-answer latency of messages created since {@code since}: {avg, p95} ms, 0 when none. */
  long[] latencySince(Instant since);

  /** LLM usage per provider since {@code since} with its exhaustion state, most requests first. */
  List<ProviderUsage> llmByProviderSince(LocalDate since);

  /** The newest readings, without any text. */
  List<RecentReading> recent(int limit);
}
