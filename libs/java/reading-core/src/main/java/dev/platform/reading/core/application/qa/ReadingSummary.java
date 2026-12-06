package dev.platform.reading.core.application.qa;

import java.time.Instant;
import java.util.UUID;

/** One line of the caller's Q&A history. */
public record ReadingSummary(
    UUID readingId,
    QaKind kind,
    String topicKey,
    QaStatus status,
    Instant createdAt,
    int followUpsLeft) {}
