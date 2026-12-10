package dev.platform.reading.core.application.qa.admin;

import java.time.Instant;
import java.util.UUID;

/**
 * One reading as the admin list and detail see it, ciphertext still encrypted: no subject, chart or
 * birth data. {@code firstQuestionEnc} is message 0's question; {@code provider} its answer's
 * provider (null when unanswered); {@code review} null when not reviewed.
 */
public record AdminRow(
    UUID readingId,
    Instant createdAt,
    String topic,
    AdminKind kind,
    AdminSource source,
    String status,
    String refusalReason,
    Integer promptVersion,
    String provider,
    int turns,
    byte[] firstQuestionEnc,
    Review review) {}
