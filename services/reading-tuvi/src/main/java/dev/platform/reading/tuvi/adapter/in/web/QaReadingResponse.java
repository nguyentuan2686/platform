package dev.platform.reading.tuvi.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.reading.tuvi.application.qa.ReadingDetail;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Body of {@code GET /tuvi/qa/readings/{id}}. Nullable fields are written as {@code null}; {@code
 * answer_source} is {@code llm}, {@code extractive} or null (not answered). {@code toString} is
 * redacted.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record QaReadingResponse(
    @JsonProperty("reading_id") UUID readingId,
    String kind,
    String topic,
    String status,
    @JsonProperty("created_at") Instant createdAt,
    @JsonProperty("retry_until") Instant retryUntil,
    @JsonProperty("follow_ups_left") int followUpsLeft,
    String notice,
    String disclaimer,
    List<Message> messages,
    @JsonProperty("answer_source") String answerSource,
    RelativeView relative) {

  @JsonInclude(JsonInclude.Include.ALWAYS)
  /** {@code topic}: the topic the message was read under (a follow-up may move to another). */
  public record Message(
      int seq,
      String question,
      String answer,
      @JsonProperty("created_at") Instant createdAt,
      String topic) {

    @Override
    public String toString() {
      return "Message[seq=" + seq + "]";
    }
  }

  static QaReadingResponse from(ReadingDetail d) {
    return new QaReadingResponse(
        d.readingId(),
        d.kind().name(),
        d.topic().name(),
        d.status().name(),
        d.createdAt(),
        d.retryUntil(),
        d.followUpsLeft(),
        d.notice(),
        d.disclaimer(),
        d.messages().stream()
            .map(
                m ->
                    new Message(
                        m.seq(),
                        m.question(),
                        m.answer(),
                        m.createdAt(),
                        (m.topic() == null ? d.topic() : m.topic()).name()))
            .toList(),
        d.answerSource() == null ? null : d.answerSource().wire(),
        RelativeView.of(d.relative()));
  }

  @Override
  public String toString() {
    return "QaReadingResponse[readingId=" + readingId + "]";
  }
}
