package dev.platform.findsvc.application.port;

import dev.platform.findsvc.application.PostQuery;
import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostDocHash;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PostRepository {

  Optional<Post> findById(UUID id);

  /** Inserts or replaces the post; an existing document hash is left as it is. */
  void save(Post post);

  /** {@link #save} and insert-or-replace the post's document hash, atomically. */
  void saveWithDocHash(Post post, PostDocHash hash);

  /** {@link #save} and delete the post's document hash, atomically. */
  void saveDroppingDocHash(Post post);

  /** Deletes the post and, by cascade, its document hash. */
  void delete(UUID id);

  /**
   * OPEN posts not expired at {@code query.now()}, matching the filters, after the cursor, ordered
   * by boosted_until desc nulls last, created_at desc, id; at most {@code query.limit()} rows.
   */
  List<Post> list(PostQuery query);

  /** Every post of the owner, newest first. */
  List<Post> findByOwner(UUID owner);

  long countCreatedSince(UUID owner, Instant since);
}
