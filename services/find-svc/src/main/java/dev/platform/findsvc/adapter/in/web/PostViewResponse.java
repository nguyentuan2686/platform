package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.adapter.json.AttributesJson;
import dev.platform.findsvc.application.PostView;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.Side;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** GET /find/posts/{id}. */
public record PostViewResponse(
    UUID id,
    PostDomain domain,
    Side side,
    String title,
    String description,
    LocationJson location,
    @JsonProperty("event_date") LocalDate eventDate,
    @JsonProperty("date_from") LocalDate dateFrom,
    @JsonProperty("date_to") LocalDate dateTo,
    PostStatus status,
    @JsonProperty("expires_at") Instant expiresAt,
    JsonNode attributes,
    List<Image> images,
    boolean mine,
    @JsonProperty("created_at") Instant createdAt) {

  public record Image(UUID id) {}

  static PostViewResponse of(PostView v) {
    return new PostViewResponse(
        v.id(),
        v.domain(),
        v.side(),
        v.title(),
        v.description(),
        LocationJson.of(v.location()),
        v.eventDate(),
        v.dateFrom(),
        v.dateTo(),
        v.status(),
        v.expiresAt(),
        AttributesJson.toTree(v.attributes()),
        v.images().stream().map(Image::new).toList(),
        v.mine(),
        v.createdAt());
  }
}
