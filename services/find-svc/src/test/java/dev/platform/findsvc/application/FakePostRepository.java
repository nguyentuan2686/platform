package dev.platform.findsvc.application;

import dev.platform.findsvc.application.port.PostRepository;
import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostDocHash;
import dev.platform.findsvc.domain.post.PostStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** In-memory {@link PostRepository} with the same ordering and cursor rules as the SQL one. */
class FakePostRepository implements PostRepository {

  final Map<UUID, Post> posts = new LinkedHashMap<>();
  final Map<UUID, PostDocHash> hashes = new LinkedHashMap<>();

  static final Comparator<Post> ORDER =
      Comparator.comparing(FakePostRepository::boost)
          .reversed()
          .thenComparing(Comparator.comparing(Post::createdAt).reversed())
          .thenComparing(Post::id);

  private static Instant boost(Post p) {
    return p.boostedUntil() == null ? Instant.EPOCH : p.boostedUntil();
  }

  @Override
  public Optional<Post> findById(UUID id) {
    return Optional.ofNullable(posts.get(id));
  }

  @Override
  public void save(Post post) {
    posts.put(post.id(), post);
  }

  @Override
  public void saveWithDocHash(Post post, PostDocHash hash) {
    posts.put(post.id(), post);
    hashes.put(post.id(), hash);
  }

  @Override
  public void saveDroppingDocHash(Post post) {
    posts.put(post.id(), post);
    hashes.remove(post.id());
  }

  @Override
  public void delete(UUID id) {
    posts.remove(id);
    hashes.remove(id);
  }

  @Override
  public List<Post> list(PostQuery q) {
    var out = new ArrayList<Post>();
    for (var p : posts.values()) {
      if (p.status() != PostStatus.OPEN || !p.expiresAt().isAfter(q.now())) {
        continue;
      }
      if (q.domain() != null && p.domain() != q.domain()) {
        continue;
      }
      if (q.side() != null && p.side() != q.side()) {
        continue;
      }
      if (q.provinceNew() != null && !q.provinceNew().equals(p.location().provinceNew())) {
        continue;
      }
      if (q.after() != null) {
        var key =
            new Post(
                q.after().id(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                q.after().boostedUntil(),
                null,
                q.after().createdAt(),
                null);
        if (ORDER.compare(p, key) <= 0) {
          continue;
        }
      }
      out.add(p);
    }
    out.sort(ORDER);
    return out.subList(0, Math.min(q.limit(), out.size()));
  }

  @Override
  public List<Post> findByOwner(UUID owner) {
    return posts.values().stream()
        .filter(p -> p.ownerAccountId().equals(owner))
        .sorted(Comparator.comparing(Post::createdAt).reversed())
        .toList();
  }

  @Override
  public long countCreatedSince(UUID owner, Instant since) {
    return posts.values().stream()
        .filter(p -> p.ownerAccountId().equals(owner) && !p.createdAt().isBefore(since))
        .count();
  }
}
