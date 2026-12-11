package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.application.PostSummary;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.Side;
import java.time.Instant;
import java.util.UUID;

/** A row of GET /find/posts and GET /find/me/posts. */
public record PostSummaryResponse(
    UUID id,
    PostDomain domain,
    Side side,
    String title,
    @JsonProperty("province_new") String provinceNew,
    PostStatus status,
    @JsonProperty("created_at") Instant createdAt,
    @JsonProperty("thumbnail_image_id") UUID thumbnailImageId) {

  static PostSummaryResponse of(PostSummary s) {
    return new PostSummaryResponse(
        s.id(),
        s.domain(),
        s.side(),
        s.title(),
        s.provinceNew(),
        s.status(),
        s.createdAt(),
        s.thumbnailImageId());
  }
}
