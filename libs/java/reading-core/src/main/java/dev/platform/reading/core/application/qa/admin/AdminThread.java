package dev.platform.reading.core.application.qa.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A reading's full thread for the owner: no birth data, chart, subject, account or email. {@code
 * promptVersion} is null for readings from before it was recorded; {@code review} null when none.
 */
public record AdminThread(
    UUID readingId,
    Instant createdAt,
    String topic,
    AdminKind kind,
    AdminSource source,
    String status,
    String refusalReason,
    Integer promptVersion,
    List<Turn> turns,
    Review review) {

  /**
   * {@code source} is null while the turn is unanswered; {@code question}/{@code answer} are null
   * when absent or unreadable.
   */
  public record Turn(
      int seq,
      String question,
      String answer,
      AdminSource source,
      String provider,
      Instant createdAt,
      Instant answeredAt) {}
}
