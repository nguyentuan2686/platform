package dev.platform.reading.tuvi.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.reading.core.application.qa.admin.QaDashboard;
import dev.platform.reading.core.application.qa.admin.QaDashboardUseCase;
import dev.platform.reading.tuvi.application.usage.Feature;
import dev.platform.reading.tuvi.application.usage.FeatureUseUseCase;
import dev.platform.starter.stats.SeriesPoint;
import dev.platform.starter.stats.StatWindow;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * The owner's Q&A, LLM and free-tool dashboard. Same guard as {@code /tuvi/admin/qa}: {@code
 * X-Internal-Token}, {@code X-Admin-Token} and {@code X-Admin-Account} (audit log). No question
 * text, birth data or asker in the answer.
 */
@RestController
public class AdminDashboardController {

  private final QaDashboardUseCase dashboard;
  private final FeatureUseUseCase features;

  public AdminDashboardController(QaDashboardUseCase dashboard, FeatureUseUseCase features) {
    this.dashboard = dashboard;
    this.features = features;
  }

  record Unanswered(
      long pending,
      long retrying,
      long failed,
      @JsonProperty("refund_pending") long refundPending,
      @JsonProperty("refused_d30") long refusedD30) {}

  record Latency(long avg, long p95) {}

  record ProviderBody(
      String provider,
      long requests,
      @JsonProperty("prompt_tokens") long promptTokens,
      @JsonProperty("completion_tokens") long completionTokens,
      @JsonProperty("cost_micro_usd") long costMicroUsd,
      @JsonProperty("exhausted_until") Instant exhaustedUntil) {}

  record Llm(
      StatWindow requests,
      @JsonProperty("cost_micro_usd") StatWindow costMicroUsd,
      @JsonProperty("by_provider_d30") List<ProviderBody> byProviderD30) {}

  record Features(
      StatWindow chart,
      @JsonProperty("number_check") StatWindow numberCheck,
      StatWindow year,
      StatWindow today) {}

  record Series(
      List<SeriesPoint> questions,
      List<SeriesPoint> answered,
      List<SeriesPoint> unanswered,
      @JsonProperty("llm_cost_micro_usd") List<SeriesPoint> llmCostMicroUsd) {}

  record TopicBody(String topic, long count) {}

  record RecentBody(
      UUID id,
      String kind,
      String topic,
      String status,
      @JsonProperty("created_at") Instant createdAt,
      @JsonProperty("answered_at") Instant answeredAt) {}

  record DashboardBody(
      StatWindow questions,
      @JsonProperty("follow_ups") StatWindow followUps,
      StatWindow answered,
      Unanswered unanswered,
      @JsonProperty("by_kind_d30") Map<String, Long> byKindD30,
      @JsonProperty("by_topic_d30") List<TopicBody> byTopicD30,
      @JsonProperty("latency_ms_d7") Latency latencyMsD7,
      Llm llm,
      Features features,
      Series series,
      List<RecentBody> recent) {}

  @GetMapping("/tuvi/admin/dashboard")
  DashboardBody dashboard(
      @RequestHeader(value = QaAdminController.ADMIN_HEADER, required = false) String adminId) {
    String who = QaAdminController.adminId(adminId);
    QaDashboard d = dashboard.dashboard(who);
    Map<Feature, StatWindow> f = features.windows();
    QaDashboard.Unanswered u = d.unanswered();
    return new DashboardBody(
        d.questions(),
        d.followUps(),
        d.answered(),
        new Unanswered(u.pending(), u.retrying(), u.failed(), u.refundPending(), u.refusedD30()),
        d.byKindD30(),
        d.byTopicD30().stream().map(t -> new TopicBody(t.topic(), t.count())).toList(),
        new Latency(d.latencyD7().avg(), d.latencyD7().p95()),
        new Llm(
            d.llm().requests(),
            d.llm().costMicroUsd(),
            d.llm().byProviderD30().stream()
                .map(
                    p ->
                        new ProviderBody(
                            p.provider(),
                            p.requests(),
                            p.promptTokens(),
                            p.completionTokens(),
                            p.costMicroUsd(),
                            p.exhaustedUntil()))
                .toList()),
        new Features(
            f.get(Feature.CHART),
            f.get(Feature.NUMBER_CHECK),
            f.get(Feature.YEAR),
            f.get(Feature.TODAY)),
        new Series(
            d.series().questions(),
            d.series().answered(),
            d.series().unanswered(),
            d.series().llmCostMicroUsd()),
        d.recent().stream()
            .map(
                r ->
                    new RecentBody(
                        r.id(), r.kind(), r.topic(), r.status(), r.createdAt(), r.answeredAt()))
            .toList());
  }
}
