package dev.platform.reading.tuvi.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.reading.core.application.qa.admin.AdminItem;
import dev.platform.reading.core.application.qa.admin.AdminPage;
import dev.platform.reading.core.application.qa.admin.AdminSource;
import dev.platform.reading.core.application.qa.admin.AdminStats;
import dev.platform.reading.core.application.qa.admin.AdminThread;
import dev.platform.reading.core.application.qa.admin.Review;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Bodies of the {@code /tuvi/admin/qa} API (contracts/openapi/reading-tuvi.yaml). */
final class QaAdminResponses {

  private QaAdminResponses() {}

  record ReviewBody(String rating, String note, @JsonProperty("reviewed_at") Instant reviewedAt) {

    static ReviewBody from(Review r) {
      return r == null ? null : new ReviewBody(r.rating().wire(), r.note(), r.reviewedAt());
    }
  }

  record Item(
      @JsonProperty("reading_id") UUID readingId,
      @JsonProperty("created_at") Instant createdAt,
      String topic,
      String kind,
      String source,
      String provider,
      int turns,
      @JsonProperty("first_question") String firstQuestion,
      String rating) {

    static Item from(AdminItem i) {
      return new Item(
          i.readingId(),
          i.createdAt(),
          i.topic(),
          i.kind().wire(),
          i.source().wire(),
          i.provider(),
          i.turns(),
          i.firstQuestion(),
          i.rating() == null ? null : i.rating().wire());
    }
  }

  record Search(int scanned, int limit, boolean truncated) {}

  record ListBody(
      LocalDate from,
      LocalDate to,
      int page,
      int size,
      int total,
      @JsonProperty("has_more") boolean hasMore,
      Search search,
      List<Item> items) {

    static ListBody from(AdminPage p) {
      return new ListBody(
          p.from(),
          p.to(),
          p.page(),
          p.size(),
          p.total(),
          p.hasMore(),
          p.search() == null
              ? null
              : new Search(p.search().scanned(), p.search().limit(), p.search().truncated()),
          p.items().stream().map(Item::from).toList());
    }
  }

  record Turn(
      int seq,
      String question,
      String answer,
      String source,
      String provider,
      @JsonProperty("created_at") Instant createdAt,
      @JsonProperty("answered_at") Instant answeredAt) {}

  record ThreadBody(
      @JsonProperty("reading_id") UUID readingId,
      @JsonProperty("created_at") Instant createdAt,
      String topic,
      String kind,
      String source,
      String status,
      @JsonProperty("refusal_reason") String refusalReason,
      @JsonProperty("prompt_version") Integer promptVersion,
      List<Turn> turns,
      ReviewBody review) {

    static ThreadBody from(AdminThread t) {
      return new ThreadBody(
          t.readingId(),
          t.createdAt(),
          t.topic(),
          t.kind().wire(),
          t.source().wire(),
          t.status(),
          t.refusalReason(),
          t.promptVersion(),
          t.turns().stream()
              .map(
                  m ->
                      new Turn(
                          m.seq(),
                          m.question(),
                          m.answer(),
                          m.source() == null ? null : m.source().wire(),
                          m.provider(),
                          m.createdAt(),
                          m.answeredAt()))
              .toList(),
          ReviewBody.from(t.review()));
    }
  }

  record Window(
      int total,
      @JsonProperty("by_source") Map<String, Integer> bySource,
      @JsonProperty("refusal_rate") double refusalRate,
      @JsonProperty("avg_latency_ms") Long avgLatencyMs,
      @JsonProperty("p95_latency_ms") Long p95LatencyMs) {

    static Window from(AdminStats.Window w) {
      Map<String, Integer> counts = new LinkedHashMap<>();
      for (AdminSource s : AdminSource.values()) {
        counts.put(s.wire(), w.bySource().getOrDefault(s, 0));
      }
      return new Window(w.total(), counts, w.refusalRate(), w.avgLatencyMs(), w.p95LatencyMs());
    }
  }

  record StatsBody(Window today, Window week) {

    static StatsBody from(AdminStats s) {
      return new StatsBody(Window.from(s.today()), Window.from(s.week()));
    }
  }

  /** Request body of {@code PUT /tuvi/admin/qa/{id}/review}. */
  record ReviewRequest(String rating, String note) {}
}
