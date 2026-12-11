package dev.platform.findsvc.domain.post;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A stored post. Document numbers are never part of it: only their hashes, stored apart. */
public record Post(
    UUID id,
    UUID ownerAccountId,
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
    Instant boostedUntil,
    Attributes attributes,
    Instant createdAt,
    Instant updatedAt) {

  /** The status as readers see it: an open post past its expiry reads as EXPIRED. */
  public PostStatus statusAt(Instant now) {
    return status == PostStatus.OPEN && expiresAt.isBefore(now) ? PostStatus.EXPIRED : status;
  }

  public boolean ownedBy(UUID accountId) {
    return ownerAccountId.equals(accountId);
  }

  public Post withStatus(PostStatus newStatus, Instant now) {
    return new Post(
        id,
        ownerAccountId,
        domain,
        side,
        title,
        description,
        location,
        eventDate,
        dateFrom,
        dateTo,
        newStatus,
        expiresAt,
        boostedUntil,
        attributes,
        createdAt,
        now);
  }

  public Post withExpiry(Instant newExpiresAt, Instant now) {
    return new Post(
        id,
        ownerAccountId,
        domain,
        side,
        title,
        description,
        location,
        eventDate,
        dateFrom,
        dateTo,
        status,
        newExpiresAt,
        boostedUntil,
        attributes,
        createdAt,
        now);
  }

  /** The item category of a lost-item post, else null. */
  public String itemCategory() {
    return attributes instanceof LostItemAttrs a ? a.category() : null;
  }
}
