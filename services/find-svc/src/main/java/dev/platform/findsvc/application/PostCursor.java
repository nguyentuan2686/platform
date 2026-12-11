package dev.platform.findsvc.application;

import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostRejected;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;

/** The sort key of the last post of a page; opaque to clients as URL-safe base64. */
public record PostCursor(Instant boostedUntil, Instant createdAt, UUID id) {

  static PostCursor of(Post post) {
    return new PostCursor(post.boostedUntil(), post.createdAt(), post.id());
  }

  String encode() {
    var raw = (boostedUntil == null ? "" : boostedUntil.toString()) + "|" + createdAt + "|" + id;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
  }

  /** Throws {@link PostRejected} on field {@code cursor} when the value was not made by us. */
  static PostCursor decode(String value) {
    try {
      var raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
      var parts = raw.split("\\|", -1);
      if (parts.length != 3) {
        throw invalid();
      }
      return new PostCursor(
          parts[0].isEmpty() ? null : Instant.parse(parts[0]),
          Instant.parse(parts[1]),
          UUID.fromString(parts[2]));
    } catch (IllegalArgumentException | DateTimeParseException e) {
      throw invalid();
    }
  }

  private static PostRejected invalid() {
    return new PostRejected("cursor", "invalid");
  }
}
