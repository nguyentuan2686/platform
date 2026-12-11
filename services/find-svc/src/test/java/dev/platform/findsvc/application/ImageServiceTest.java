package dev.platform.findsvc.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.findsvc.application.port.ImageProcessor;
import dev.platform.findsvc.application.port.ImageRejected;
import dev.platform.findsvc.application.port.ProcessedImage;
import dev.platform.findsvc.domain.Viewer;
import dev.platform.findsvc.domain.post.LostItemAttrs;
import dev.platform.findsvc.domain.post.PetAttrs;
import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostFixtures;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.Side;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ImageServiceTest {

  static final Instant NOW = Instant.parse("2026-12-12T03:00:00Z");

  final Viewer owner = new Viewer(UUID.randomUUID());
  final Viewer other = new Viewer(UUID.randomUUID());
  final FakePostRepository posts = new FakePostRepository();
  final FakeImageStore store = new FakeImageStore();
  final ImageProcessor processor =
      bytes -> {
        if (bytes.length == 0) {
          throw new ImageRejected("unsupported_type");
        }
        return new ProcessedImage(new byte[] {1, 2, 3}, 10, 10);
      };
  final ImageService service = new ImageService(posts, store, processor, PostFixtures.DICTIONARY);

  private UUID post(PostStatus status, dev.platform.findsvc.domain.post.Attributes attrs) {
    var domain = attrs instanceof PetAttrs ? PostDomain.PET : PostDomain.LOST_ITEM;
    var post =
        new Post(
            UUID.randomUUID(),
            owner.accountId(),
            domain,
            Side.LOST,
            "t",
            null,
            PostFixtures.hanoi(),
            LocalDate.of(2026, 12, 12),
            null,
            null,
            status,
            NOW.plusSeconds(3600),
            null,
            attrs,
            NOW,
            NOW);
    posts.save(post);
    return post.id();
  }

  private UUID pet() {
    return post(PostStatus.OPEN, new PetAttrs("dog", null, null, null, null, null));
  }

  @Test
  void the_owner_adds_up_to_four_images_and_the_fifth_conflicts() {
    var id = pet();

    for (int i = 0; i < 4; i++) {
      service.add(owner, id, new byte[] {9});
    }

    assertThat(store.list(id)).hasSize(4);
    assertThatThrownBy(() -> service.add(owner, id, new byte[] {9}))
        .isInstanceOfSatisfying(
            PostRefused.class,
            e -> {
              assertThat(e.kind()).isEqualTo(PostRefused.Kind.CONFLICT);
              assertThat(e.reason()).isEqualTo("too_many_images");
            });
  }

  @Test
  void a_document_category_post_refuses_images() {
    var id = post(PostStatus.OPEN, new LostItemAttrs("doc.national_id", null, null, null));

    assertThatThrownBy(() -> service.add(owner, id, new byte[] {9}))
        .isInstanceOfSatisfying(
            PostRefused.class,
            e -> {
              assertThat(e.kind()).isEqualTo(PostRefused.Kind.UNPROCESSABLE);
              assertThat(e.reason()).isEqualTo("images_not_allowed");
            });
  }

  @Test
  void a_non_owner_and_a_missing_post_read_as_not_found() {
    var id = pet();

    assertThatThrownBy(() -> service.add(other, id, new byte[] {9}))
        .isInstanceOfSatisfying(
            PostRefused.class, e -> assertThat(e.kind()).isEqualTo(PostRefused.Kind.NOT_FOUND));
    assertThatThrownBy(() -> service.add(owner, UUID.randomUUID(), new byte[] {9}))
        .isInstanceOfSatisfying(
            PostRefused.class, e -> assertThat(e.kind()).isEqualTo(PostRefused.Kind.NOT_FOUND));
  }

  @Test
  void a_hidden_post_takes_no_new_images() {
    var id = post(PostStatus.HIDDEN, new PetAttrs("dog", null, null, null, null, null));

    assertThatThrownBy(() -> service.add(owner, id, new byte[] {9}))
        .isInstanceOfSatisfying(
            PostRefused.class, e -> assertThat(e.reason()).isEqualTo("post_hidden"));
  }

  @Test
  void a_rejected_image_stores_nothing() {
    var id = pet();

    assertThatThrownBy(() -> service.add(owner, id, new byte[0])).isInstanceOf(ImageRejected.class);
    assertThat(store.list(id)).isEmpty();
  }

  @Test
  void delete_is_owner_only_and_removes_the_image() {
    var id = pet();
    var image = service.add(owner, id, new byte[] {9});

    assertThatThrownBy(() -> service.delete(other, id, image)).isInstanceOf(PostRefused.class);
    service.delete(owner, id, image);

    assertThat(store.list(id)).isEmpty();
    assertThatThrownBy(() -> service.delete(owner, id, image)).isInstanceOf(PostRefused.class);
  }

  @Test
  void content_is_public_unless_the_post_is_hidden_or_gone() {
    var id = pet();
    var image = service.add(owner, id, new byte[] {9});

    assertThat(service.content(image))
        .hasValueSatisfying(b -> assertThat(b).containsExactly(1, 2, 3));
    assertThat(service.content(UUID.randomUUID())).isEmpty();

    posts.save(posts.findById(id).orElseThrow().withStatus(PostStatus.HIDDEN, NOW));
    assertThat(service.content(image)).isEmpty();

    posts.delete(id);
    assertThat(service.content(image)).isEmpty();
    assertThat(List.of(image)).hasSize(1);
  }
}
