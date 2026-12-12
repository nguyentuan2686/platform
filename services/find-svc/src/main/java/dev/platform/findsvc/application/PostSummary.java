package dev.platform.findsvc.application;

import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.Side;
import java.time.Instant;
import java.util.UUID;

/** A list row. {@code thumbnailImageId} stays null until images exist (Task 6). */
public record PostSummary(
    UUID id,
    PostDomain domain,
    Side side,
    String title,
    String provinceNew,
    PostStatus status,
    Instant createdAt,
    UUID thumbnailImageId) {}
