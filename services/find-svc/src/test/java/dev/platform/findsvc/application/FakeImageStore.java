package dev.platform.findsvc.application;

import dev.platform.findsvc.application.port.ImageStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** In-memory {@link ImageStore}; ids per post keep insertion order. */
class FakeImageStore implements ImageStore {

  final Map<UUID, UUID> postOf = new LinkedHashMap<>();
  final Map<UUID, byte[]> content = new LinkedHashMap<>();

  @Override
  public List<UUID> list(UUID postId) {
    var ids = new ArrayList<UUID>();
    postOf.forEach(
        (image, post) -> {
          if (post.equals(postId)) {
            ids.add(image);
          }
        });
    return ids;
  }

  @Override
  public Optional<UUID> addIfRoom(UUID postId, byte[] jpeg, int max) {
    if (list(postId).size() >= max) {
      return Optional.empty();
    }
    var id = UUID.randomUUID();
    postOf.put(id, postId);
    content.put(id, jpeg);
    return Optional.of(id);
  }

  @Override
  public boolean delete(UUID postId, UUID imageId) {
    if (!postId.equals(postOf.get(imageId))) {
      return false;
    }
    postOf.remove(imageId);
    content.remove(imageId);
    return true;
  }

  @Override
  public Optional<StoredImage> find(UUID imageId) {
    if (!postOf.containsKey(imageId)) {
      return Optional.empty();
    }
    return Optional.of(new StoredImage(postOf.get(imageId), content.get(imageId)));
  }
}
