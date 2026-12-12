package dev.platform.findsvc.application;

import dev.platform.findsvc.application.port.ImageProcessor;
import dev.platform.findsvc.application.port.ImageStore;
import dev.platform.findsvc.application.port.PostRepository;
import dev.platform.findsvc.domain.Viewer;
import dev.platform.findsvc.domain.dictionary.Dictionary;
import dev.platform.findsvc.domain.image.ImagePolicy;
import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostStatus;
import java.util.Optional;
import java.util.UUID;

/** Images of a post: the owner adds and removes them, everyone reads them while the post shows. */
public class ImageService {

  private final PostRepository posts;
  private final ImageStore store;
  private final ImageProcessor processor;
  private final Dictionary dictionary;

  public ImageService(
      PostRepository posts, ImageStore store, ImageProcessor processor, Dictionary dictionary) {
    this.posts = posts;
    this.store = store;
    this.processor = processor;
    this.dictionary = dictionary;
  }

  /** The new image id; throws {@code ImageRejected} for a file that cannot be used. */
  public UUID add(Viewer viewer, UUID postId, byte[] upload) {
    var post = owned(viewer, postId);
    if (post.status() == PostStatus.HIDDEN) {
      throw new PostRefused(PostRefused.Kind.CONFLICT, "post_hidden");
    }
    var category = post.itemCategory();
    if (category != null && dictionary.isDocument(category)) {
      throw new PostRefused(PostRefused.Kind.UNPROCESSABLE, "images_not_allowed");
    }
    if (store.list(postId).size() >= ImagePolicy.MAX_PER_POST) {
      throw tooMany();
    }
    var processed = processor.process(upload);
    return store
        .addIfRoom(postId, processed.jpeg(), ImagePolicy.MAX_PER_POST)
        .orElseThrow(
            () ->
                // Full after a concurrent upload, or the post vanished meanwhile.
                posts.findById(postId).isPresent()
                    ? tooMany()
                    : new PostRefused(PostRefused.Kind.NOT_FOUND, "not_found"));
  }

  public void delete(Viewer viewer, UUID postId, UUID imageId) {
    owned(viewer, postId);
    if (!store.delete(postId, imageId)) {
      throw new PostRefused(PostRefused.Kind.NOT_FOUND, "not_found");
    }
  }

  /** The JPEG bytes; empty when the image or its post is gone or the post is hidden. */
  public Optional<byte[]> content(UUID imageId) {
    return store
        .find(imageId)
        .filter(
            image ->
                posts
                    .findById(image.postId())
                    .map(post -> post.status() != PostStatus.HIDDEN)
                    .orElse(false))
        .map(ImageStore.StoredImage::jpeg);
  }

  private Post owned(Viewer viewer, UUID postId) {
    return posts
        .findById(postId)
        .filter(p -> p.ownedBy(viewer.accountId()))
        .orElseThrow(() -> new PostRefused(PostRefused.Kind.NOT_FOUND, "not_found"));
  }

  private static PostRefused tooMany() {
    return new PostRefused(PostRefused.Kind.CONFLICT, "too_many_images");
  }
}
