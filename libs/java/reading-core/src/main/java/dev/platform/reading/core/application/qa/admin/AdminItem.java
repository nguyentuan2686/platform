package dev.platform.reading.core.application.qa.admin;

import java.time.Instant;
import java.util.UUID;

/**
 * One list entry; {@code firstQuestion} is cut to {@link QaAdminUseCase#PREVIEW_CHARS} (null when
 * it cannot be decrypted); {@code rating} null when not reviewed.
 */
public record AdminItem(
    UUID readingId,
    Instant createdAt,
    String topic,
    AdminKind kind,
    AdminSource source,
    String provider,
    int turns,
    String firstQuestion,
    Rating rating) {}
