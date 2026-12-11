package dev.platform.findsvc.application;

import static dev.platform.findsvc.domain.post.PostFixtures.document;
import static dev.platform.findsvc.domain.post.PostFixtures.lostItem;
import static dev.platform.findsvc.domain.post.PostFixtures.pet;
import static dev.platform.findsvc.domain.post.PostFixtures.purpose;
import static dev.platform.findsvc.domain.post.PostFixtures.roommate;
import static dev.platform.findsvc.domain.post.PostFixtures.study;
import static dev.platform.findsvc.domain.post.PostFixtures.withAttrs;
import static dev.platform.findsvc.domain.post.PostFixtures.withDoc;
import static dev.platform.findsvc.domain.post.PostFixtures.withTitle;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.findsvc.adapter.out.crypto.HmacDocHasher;
import dev.platform.findsvc.application.port.ProfileRepository;
import dev.platform.findsvc.domain.Viewer;
import dev.platform.findsvc.domain.post.DocSecret;
import dev.platform.findsvc.domain.post.LostItemAttrs;
import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostFixtures;
import dev.platform.findsvc.domain.post.PostRejected;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.profile.FindProfile;
import dev.platform.findsvc.domain.profile.Gender;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PostServiceTest {

  // 10:00 in Ho Chi Minh City on 2026-12-12 (PostFixtures.TODAY).
  static final Instant NOW = Instant.parse("2026-12-12T03:00:00Z");

  final Viewer owner = new Viewer(UUID.randomUUID());
  final Viewer other = new Viewer(UUID.randomUUID());
  final Map<UUID, FindProfile> profileStore = new ConcurrentHashMap<>();
  final FakePostRepository repository = new FakePostRepository();
  final FakeImageStore images = new FakeImageStore();
  final HmacDocHasher hasher = new HmacDocHasher("test-pepper");
  Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  PostService service;

  @BeforeEach
  void setUp() {
    service = service(clock);
    profile(owner, 1995);
    profile(other, 1990);
  }

  private PostService service(Clock c) {
    var profiles =
        new ProfileService(
            new ProfileRepository() {
              @Override
              public Optional<FindProfile> find(UUID accountId) {
                return Optional.ofNullable(profileStore.get(accountId));
              }

              @Override
              public void save(FindProfile profile) {
                profileStore.put(profile.accountId(), profile);
              }
            },
            c);
    return new PostService(repository, images, profiles, PostFixtures.validator(), hasher, c);
  }

  private void profile(Viewer viewer, int birthYear) {
    profileStore.put(
        viewer.accountId(), new FindProfile(viewer.accountId(), Gender.FEMALE, birthYear, NOW));
  }

  @Test
  void no_profile_is_profile_missing() {
    var stranger = new Viewer(UUID.randomUUID());

    assertThatThrownBy(() -> service.create(stranger, lostItem()))
        .isInstanceOfSatisfying(
            PostRefused.class,
            ex -> {
              assertThat(ex.reason()).isEqualTo("profile_missing");
              assertThat(ex.kind()).isEqualTo(PostRefused.Kind.FORBIDDEN);
            });
  }

  @Test
  void a_17_year_old_may_post_study_but_not_roommate_travel_or_lost_items() {
    var teen = new Viewer(UUID.randomUUID());
    profile(teen, 2009);

    assertThat(service.create(teen, study())).isNotNull();
    for (var draft : java.util.List.of(roommate(), purpose(), lostItem(), pet())) {
      assertThatThrownBy(() -> service.create(teen, draft))
          .isInstanceOfSatisfying(
              PostRefused.class, ex -> assertThat(ex.reason()).isEqualTo("age_restricted"));
    }
  }

  @Test
  void the_sixth_post_of_a_local_day_is_rate_limited() {
    for (int i = 0; i < 5; i++) {
      service.create(owner, lostItem());
    }

    assertThatThrownBy(() -> service.create(owner, lostItem()))
        .isInstanceOfSatisfying(
            PostRefused.class,
            ex -> {
              assertThat(ex.reason()).isEqualTo("rate_limited");
              assertThat(ex.kind()).isEqualTo(PostRefused.Kind.RATE_LIMITED);
            });
    // another account is not affected
    assertThat(service.create(other, lostItem())).isNotNull();
  }

  @Test
  void the_daily_limit_resets_at_local_midnight() {
    // 23:30 on 2026-12-11 in Ho Chi Minh City
    var yesterday = service(Clock.fixed(Instant.parse("2026-12-11T16:30:00Z"), ZoneOffset.UTC));
    for (int i = 0; i < 5; i++) {
      yesterday.create(owner, lostItem());
    }

    assertThat(service.create(owner, lostItem())).isNotNull();
  }

  @Test
  void doc_number_on_a_wallet_is_rejected() {
    var draft = withDoc(lostItem(), new DocSecret("001092001234", null));

    assertThatThrownBy(() -> service.create(owner, draft))
        .isInstanceOfSatisfying(
            PostRejected.class, ex -> assertThat(ex.reason()).isEqualTo("doc_number_not_allowed"));
    assertThat(repository.posts).isEmpty();
  }

  @Test
  void a_document_post_stores_only_hashes() {
    var id = service.create(owner, document());

    var stored = repository.hashes.get(id);
    assertThat(stored.category()).isEqualTo("doc.national_id");
    assertThat(stored.hashes().number())
        .isEqualTo(hasher.hash("doc.national_id", new DocSecret("001092001234", null)).number());
    assertThat(stored.hashes().holderName()).hasSize(32);
    assertThat(repository.posts.get(id).toString()).doesNotContain("092");
  }

  @Test
  void create_sets_owner_open_status_and_30_day_expiry() {
    var id = service.create(owner, pet());

    var post = repository.posts.get(id);
    assertThat(post.ownerAccountId()).isEqualTo(owner.accountId());
    assertThat(post.status()).isEqualTo(PostStatus.OPEN);
    assertThat(post.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(30)));
    assertThat(post.title()).isEqualTo("Lạc chó ở Hà Nội");
    assertThat(post.createdAt()).isEqualTo(NOW);
  }

  @Test
  void a_purpose_post_expires_after_its_last_day() {
    var id = service.create(owner, purpose());

    // date_to is 2026-12-24; the post expires at local midnight after it
    assertThat(repository.posts.get(id).expiresAt())
        .isEqualTo(Instant.parse("2026-12-24T17:00:00Z"));
  }

  @Test
  void replace_by_another_account_is_not_found() {
    var id = service.create(owner, lostItem());

    assertThatThrownBy(() -> service.replace(other, id, lostItem()))
        .isInstanceOfSatisfying(
            PostRefused.class,
            ex -> {
              assertThat(ex.reason()).isEqualTo("not_found");
              assertThat(ex.kind()).isEqualTo(PostRefused.Kind.NOT_FOUND);
            });
    for (Runnable r :
        java.util.List.<Runnable>of(
            () -> service.setStatus(other, id, PostStatus.RESOLVED),
            () -> service.renew(other, id),
            () -> service.delete(other, id))) {
      assertThatThrownBy(r::run)
          .isInstanceOfSatisfying(
              PostRefused.class, ex -> assertThat(ex.reason()).isEqualTo("not_found"));
    }
    assertThat(repository.posts).containsKey(id);
  }

  @Test
  void replace_updates_content_and_keeps_identity() {
    var id = service.create(owner, lostItem());

    service.replace(owner, id, withTitle(lostItem(), "Rơi ví ở Hồ Gươm"));

    var post = repository.posts.get(id);
    assertThat(post.title()).isEqualTo("Rơi ví ở Hồ Gươm");
    assertThat(post.ownerAccountId()).isEqualTo(owner.accountId());
    assertThat(post.createdAt()).isEqualTo(NOW);
  }

  @Test
  void replace_cannot_change_the_domain() {
    var id = service.create(owner, lostItem());

    assertThatThrownBy(() -> service.replace(owner, id, pet()))
        .isInstanceOfSatisfying(
            PostRejected.class, ex -> assertThat(ex.reason()).isEqualTo("domain_change"));
  }

  @Test
  void replace_keeps_the_doc_hash_for_the_same_category_and_drops_it_otherwise() {
    var id = service.create(owner, document());

    service.replace(owner, id, withDoc(document(), null));
    assertThat(repository.hashes).containsKey(id);

    var passport = withAttrs(lostItem(), new LostItemAttrs("doc.passport", null, null, null));
    service.replace(owner, id, passport);
    assertThat(repository.hashes).doesNotContainKey(id);

    service.replace(owner, id, withDoc(passport, new DocSecret("B1234567", null)));
    assertThat(repository.hashes.get(id).category()).isEqualTo("doc.passport");
  }

  @Test
  void status_can_be_resolved_and_reopened_but_not_hidden_by_the_owner() {
    var id = service.create(owner, lostItem());

    service.setStatus(owner, id, PostStatus.RESOLVED);
    assertThat(repository.posts.get(id).status()).isEqualTo(PostStatus.RESOLVED);
    service.setStatus(owner, id, PostStatus.OPEN);
    assertThat(repository.posts.get(id).status()).isEqualTo(PostStatus.OPEN);

    for (var s : java.util.List.of(PostStatus.HIDDEN, PostStatus.EXPIRED)) {
      assertThatThrownBy(() -> service.setStatus(owner, id, s))
          .isInstanceOfSatisfying(
              PostRejected.class, ex -> assertThat(ex.reason()).isEqualTo("invalid"));
    }
  }

  @Test
  void a_hidden_post_is_invisible_to_others_and_frozen_for_its_owner() {
    var id = service.create(owner, lostItem());
    var hidden = repository.posts.get(id);
    repository.save(copy(hidden, PostStatus.HIDDEN, hidden.expiresAt()));

    assertThat(service.publicView(id, Optional.empty())).isEmpty();
    assertThat(service.publicView(id, Optional.of(other))).isEmpty();
    assertThat(service.publicView(id, Optional.of(owner))).isPresent();
    assertThatThrownBy(() -> service.setStatus(owner, id, PostStatus.OPEN))
        .isInstanceOfSatisfying(
            PostRefused.class, ex -> assertThat(ex.reason()).isEqualTo("post_hidden"));
  }

  @Test
  void renew_extends_30_days_from_now_except_for_purpose_posts() {
    var id = service.create(owner, lostItem());
    var later = Clock.fixed(NOW.plus(Duration.ofDays(40)), ZoneOffset.UTC);

    service(later).renew(owner, id);
    assertThat(repository.posts.get(id).expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(70)));

    var purposeId = service.create(owner, purpose());
    assertThatThrownBy(() -> service.renew(owner, purposeId))
        .isInstanceOfSatisfying(
            PostRefused.class, ex -> assertThat(ex.reason()).isEqualTo("not_renewable"));
  }

  @Test
  void delete_removes_the_post_and_its_hash() {
    var id = service.create(owner, document());

    service.delete(owner, id);

    assertThat(repository.posts).doesNotContainKey(id);
    assertThat(repository.hashes).doesNotContainKey(id);
    assertThat(service.publicView(id, Optional.empty())).isEmpty();
  }

  @Test
  void public_view_rounds_the_pin_for_others_and_shows_it_exactly_to_the_owner() {
    var id = service.create(owner, lostItem());

    var anonymous = service.publicView(id, Optional.empty()).orElseThrow();
    assertThat(anonymous.mine()).isFalse();
    assertThat(anonymous.location().lat()).isEqualTo(21.03);
    assertThat(anonymous.location().lng()).isEqualTo(105.805);
    assertThat(anonymous.images()).isEmpty();

    var mine = service.publicView(id, Optional.of(owner)).orElseThrow();
    assertThat(mine.mine()).isTrue();
    assertThat(mine.location().lat()).isEqualTo(21.0285);
    assertThat(mine.location().lng()).isEqualTo(105.8048);
  }

  @Test
  void the_view_lists_image_ids_in_position_order() {
    var id = service.create(owner, pet());
    var first = images.addIfRoom(id, new byte[] {1}, 4).orElseThrow();
    var second = images.addIfRoom(id, new byte[] {2}, 4).orElseThrow();

    assertThat(service.publicView(id, Optional.empty()).orElseThrow().images())
        .containsExactly(first, second);
  }

  @Test
  void an_expired_post_reads_as_expired_and_leaves_the_list() {
    var id = service.create(owner, lostItem());
    var later = service(Clock.fixed(NOW.plus(Duration.ofDays(31)), ZoneOffset.UTC));

    assertThat(later.publicView(id, Optional.empty()).orElseThrow().status())
        .isEqualTo(PostStatus.EXPIRED);
    assertThat(later.mine(owner))
        .singleElement()
        .extracting(PostSummary::status)
        .isEqualTo(PostStatus.EXPIRED);
    assertThat(later.list(new PostService.ListRequest(null, null, null, null, null)).items())
        .isEmpty();
  }

  @Test
  void list_pages_with_an_opaque_cursor_without_duplicates() {
    var ids = new HashSet<UUID>();
    for (int i = 0; i < 25; i++) {
      var c = Clock.fixed(NOW.plusSeconds(i / 2), ZoneOffset.UTC); // pairs share created_at
      var poster = new Viewer(UUID.randomUUID());
      profile(poster, 1990);
      ids.add(service(c).create(poster, pet()));
    }

    var seen = new java.util.ArrayList<UUID>();
    var first = service.list(new PostService.ListRequest(PostDomain.PET, null, "ha-noi", null, 20));
    first.items().forEach(s -> seen.add(s.id()));
    assertThat(first.items()).hasSize(20);
    assertThat(first.nextCursor()).isNotBlank();

    var second =
        service.list(
            new PostService.ListRequest(PostDomain.PET, null, "ha-noi", first.nextCursor(), 20));
    second.items().forEach(s -> seen.add(s.id()));
    assertThat(second.items()).hasSize(5);
    assertThat(second.nextCursor()).isNull();
    assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(ids);
  }

  @Test
  void list_limit_is_clamped_and_a_bad_cursor_is_rejected() {
    assertThatThrownBy(
            () -> service.list(new PostService.ListRequest(null, null, null, "!!not-a-cursor", 5)))
        .isInstanceOfSatisfying(
            PostRejected.class,
            ex -> assertThat(ex.errors().getFirst().field()).isEqualTo("cursor"));
    assertThatThrownBy(
            () -> service.list(new PostService.ListRequest(null, null, "atlantis", null, 5)))
        .isInstanceOf(PostRejected.class);
  }

  @Test
  void list_by_old_province_code_filters_by_its_new_province() {
    service.create(owner, purpose()); // tuyen-quang

    var page =
        service.list(new PostService.ListRequest(PostDomain.PURPOSE, null, "ha-giang", null, 5));

    assertThat(page.items())
        .singleElement()
        .extracting(PostSummary::provinceNew)
        .isEqualTo("tuyen-quang");
  }

  private static Post copy(Post p, PostStatus status, Instant expiresAt) {
    return new Post(
        p.id(),
        p.ownerAccountId(),
        p.domain(),
        p.side(),
        p.title(),
        p.description(),
        p.location(),
        p.eventDate(),
        p.dateFrom(),
        p.dateTo(),
        status,
        expiresAt,
        p.boostedUntil(),
        p.attributes(),
        p.createdAt(),
        p.updatedAt());
  }
}
