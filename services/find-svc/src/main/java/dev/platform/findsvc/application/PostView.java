package dev.platform.findsvc.application;

import dev.platform.findsvc.domain.post.Attributes;
import dev.platform.findsvc.domain.post.Location;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.Side;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A post as one reader may see it: no owner id, no document data; the pin is exact only when {@code
 * mine}.
 */
public record PostView(
    UUID id,
    PostDomain domain,
    Side side,
    String title,
    String description,
    Location location,
    LocalDate eventDate,
    LocalDate dateFrom,
    LocalDate dateTo,
    PostStatus status,
    Instant expiresAt,
    Attributes attributes,
    List<UUID> images,
    boolean mine,
    Instant createdAt) {}
