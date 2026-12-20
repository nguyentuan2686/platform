package dev.platform.reading.tuvi.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.reading.tuvi.application.qa.ReadingSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Body of {@code GET /tuvi/qa/readings}: newest 50. {@code question_preview} (left out when
 * unknown) is the start of the owner's own question; {@code refused} marks a declined question;
 * {@code relative} is the person it was read for (null: the caller).
 */
public record QaListResponse(List<Item> readings) {

  public record Item(
      @JsonProperty("reading_id") UUID readingId,
      String kind,
      String topic,
      String status,
      @JsonProperty("created_at") Instant createdAt,
      @JsonProperty("follow_ups_left") int followUpsLeft,
      @JsonProperty("question_preview") @JsonInclude(JsonInclude.Include.NON_EMPTY)
          String questionPreview,
      boolean refused,
      @JsonInclude(JsonInclude.Include.ALWAYS) RelativeView relative) {

    @Override
    public String toString() {
      return "Item[readingId=" + readingId + "]";
    }
  }

  static QaListResponse from(List<ReadingSummary> list) {
    return new QaListResponse(
        list.stream()
            .map(
                s ->
                    new Item(
                        s.readingId(),
                        s.kind().name(),
                        s.topic().name(),
                        s.status().name(),
                        s.createdAt(),
                        s.followUpsLeft(),
                        s.questionPreview(),
                        s.refused(),
                        RelativeView.of(s.relative())))
            .toList());
  }

  @Override
  public String toString() {
    return "QaListResponse[size=" + readings.size() + "]";
  }
}
