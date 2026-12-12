package dev.platform.findsvc.application.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of processed post images. */
public interface ImageStore {

  /** The stored bytes and the post they belong to. */
  record StoredImage(UUID postId, byte[] jpeg) {}

  /** Image ids of a post in position order. */
  List<UUID> list(UUID postId);

  /** Appends the image unless the post already has {@code max}; empty when full or post gone. */
  Optional<UUID> addIfRoom(UUID postId, byte[] jpeg, int max);

  /** True when the image existed under that post. */
  boolean delete(UUID postId, UUID imageId);

  Optional<StoredImage> find(UUID imageId);
}
