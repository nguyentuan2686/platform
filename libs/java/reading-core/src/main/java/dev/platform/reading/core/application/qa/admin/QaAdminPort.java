package dev.platform.reading.core.application.qa.admin;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read side of {@code qa_reading}/{@code qa_message} for the owner, plus {@code qa_review}. */
public interface QaAdminPort {

  /** Readings matching {@code c}, newest first. */
  List<AdminRow> find(AdminCriteria c, int offset, int limit);

  int count(AdminCriteria c);

  Optional<AdminRow> findOne(UUID readingId);

  /** Every message of these readings, by reading then seq. */
  List<AdminTurnRow> turns(Collection<UUID> readingIds);

  /** Inserts or replaces the review; false when the reading does not exist. */
  boolean saveReview(UUID readingId, Rating rating, String note, Instant at);

  /** Aggregates of the readings created in {@code [from, to)}. */
  AdminWindowRow window(Instant from, Instant to);
}
