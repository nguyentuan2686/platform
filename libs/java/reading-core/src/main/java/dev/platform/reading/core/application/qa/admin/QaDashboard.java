package dev.platform.reading.core.application.qa.admin;

import dev.platform.starter.stats.SeriesPoint;
import dev.platform.starter.stats.StatWindow;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The owner's Q&A and LLM dashboard. Holds no question, answer, birth or account data. */
public record QaDashboard(
    StatWindow questions,
    StatWindow followUps,
    StatWindow answered,
    Unanswered unanswered,
    Map<String, Long> byKindD30,
    List<TopicCount> byTopicD30,
    Latency latencyD7,
    Llm llm,
    Series series,
    List<RecentReading> recent) {

  /** Readings now waiting or failed, and the refusals of the last 30 days. */
  public record Unanswered(
      long pending, long retrying, long failed, long refundPending, long refusedD30) {}

  public record TopicCount(String topic, long count) {}

  public record Latency(long avg, long p95) {}

  public record ProviderUsage(
      String provider,
      long requests,
      long promptTokens,
      long completionTokens,
      long costMicroUsd,
      Instant exhaustedUntil) {}

  /** LLM usage; its days are the UTC days of {@code llm_usage}, used as is. */
  public record Llm(
      StatWindow requests, StatWindow costMicroUsd, List<ProviderUsage> byProviderD30) {}

  public record Series(
      List<SeriesPoint> questions,
      List<SeriesPoint> answered,
      List<SeriesPoint> unanswered,
      List<SeriesPoint> llmCostMicroUsd) {}

  /** A reading without text: {@code kind} is paid, free or admin. */
  public record RecentReading(
      UUID id, String kind, String topic, String status, Instant createdAt, Instant answeredAt) {}
}
