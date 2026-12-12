package dev.platform.findsvc.adapter.out.persistence;

import dev.platform.findsvc.application.port.ImageStore;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

public class JdbcImageStore implements ImageStore {

  private final JdbcTemplate jdbc;
  private final TransactionTemplate tx;

  public JdbcImageStore(JdbcTemplate jdbc, TransactionTemplate tx) {
    this.jdbc = jdbc;
    this.tx = tx;
  }

  @Override
  public List<UUID> list(UUID postId) {
    return jdbc.queryForList(
        "SELECT id FROM post_image WHERE post_id = ? ORDER BY position", UUID.class, postId);
  }

  @Override
  public Optional<UUID> addIfRoom(UUID postId, byte[] jpeg, int max) {
    return tx.execute(
        status -> {
          // The post row lock serialises concurrent uploads, so the count cannot be overtaken.
          var locked = jdbc.queryForList("SELECT id FROM post WHERE id = ? FOR UPDATE", postId);
          if (locked.isEmpty()) {
            return Optional.empty();
          }
          var counts =
              jdbc.queryForMap(
                  "SELECT count(*) AS n, coalesce(max(position), -1) AS last FROM post_image"
                      + " WHERE post_id = ?",
                  postId);
          if (((Number) counts.get("n")).intValue() >= max) {
            return Optional.empty();
          }
          var id = UUID.randomUUID();
          jdbc.update(
              "INSERT INTO post_image (id, post_id, position, content, bytes, created_at)"
                  + " VALUES (?, ?, ?, ?, ?, ?)",
              id,
              postId,
              ((Number) counts.get("last")).intValue() + 1,
              jpeg,
              jpeg.length,
              OffsetDateTime.now(ZoneOffset.UTC));
          return Optional.of(id);
        });
  }

  @Override
  public boolean delete(UUID postId, UUID imageId) {
    return jdbc.update("DELETE FROM post_image WHERE id = ? AND post_id = ?", imageId, postId) > 0;
  }

  @Override
  public Optional<StoredImage> find(UUID imageId) {
    return jdbc
        .query(
            "SELECT post_id, content FROM post_image WHERE id = ?",
            (rs, row) ->
                new StoredImage(rs.getObject("post_id", UUID.class), rs.getBytes("content")),
            imageId)
        .stream()
        .findFirst();
  }
}
