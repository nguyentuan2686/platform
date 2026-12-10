package dev.platform.reading.core.application.qa.admin;

import java.time.Instant;
import java.util.UUID;

/** One stored message, still encrypted ({@code answerEnc} null while unanswered). */
public record AdminTurnRow(
    UUID readingId,
    int seq,
    byte[] questionEnc,
    byte[] answerEnc,
    String provider,
    Instant createdAt,
    Instant answeredAt) {}
