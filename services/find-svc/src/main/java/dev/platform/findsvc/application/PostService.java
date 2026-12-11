package dev.platform.findsvc.application;

import dev.platform.findsvc.application.port.DocHasher;
import dev.platform.findsvc.application.port.ImageStore;
import dev.platform.findsvc.application.port.PostRepository;
import dev.platform.findsvc.domain.Viewer;
import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostDocHash;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostDraft;
import dev.platform.findsvc.domain.post.PostRejected;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.PostValidator;
import dev.platform.findsvc.domain.post.Side;
import dev.platform.findsvc.domain.profile.AgePolicy;
import dev.platform.findsvc.domain.profile.FindProfile;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Posts of the four domains: create, replace, status, renew, delete, read and list. Document
 * numbers reach this class only inside {@code PostDraft.doc} and leave it only as hashes.
 */
public class PostService {

  static final int DAILY_LIMIT = 5;
  static final Duration LIFETIME = Duration.ofDays(30);
  static final int DEFAULT_LIMIT = 20;
  static final int MAX_LIMIT = 50;

  private final PostRepository repository;
  private final ImageStore images;
  private final ProfileService profiles;
  private final PostValidator validator;
  private final DocHasher hasher;
  private final Clock clock;

  public PostService(
      PostRepository repository,
      ImageStore images,
      ProfileService profiles,
      PostValidator validator,
      DocHasher hasher,
      Clock clock) {
    this.repository = repository;
    this.images = images;
    this.profiles = profiles;
    this.validator = validator;
    this.hasher = hasher;
    this.clock = clock;
  }

  /** A list request from the API; {@code province} may be a new or an old province code. */
  public record ListRequest(
      PostDomain domain, Side side, String province, String cursor, Integer limit) {}

  public UUID create(Viewer viewer, PostDraft draft) {
    var profile = profile(viewer);
    var today = today();
    var valid = validator.validate(draft, today);
    checkAge(profile, valid);
    var since = today.atStartOfDay(ProfileService.ZONE).toInstant();
    if (repository.countCreatedSince(viewer.accountId(), since) >= DAILY_LIMIT) {
      throw new PostRefused(PostRefused.Kind.RATE_LIMITED, "rate_limited");
    }
    var now = now();
    var post =
        new Post(
            UUID.randomUUID(),
            viewer.accountId(),
            valid.domain(),
            valid.side(),
            valid.title(),
            valid.description(),
            valid.location(),
            valid.eventDate(),
            valid.dateFrom(),
            valid.dateTo(),
            PostStatus.OPEN,
            expiry(valid, now),
            null,
            valid.attributes(),
            now,
            now);
    if (valid.doc() != null) {
      repository.saveWithDocHash(post, docHash(post, valid));
    } else {
      repository.save(post);
    }
    return post.id();
  }

  public void replace(Viewer viewer, UUID id, PostDraft draft) {
    var existing = editable(viewer, id);
    if (draft.domain() != null && draft.domain() != existing.domain()) {
      throw new PostRejected("domain", "domain_change");
    }
    var profile = profile(viewer);
    var valid = validator.validate(draft, today());
    checkAge(profile, valid);
    var now = now();
    var expiresAt =
        existing.domain() == PostDomain.PURPOSE ? expiry(valid, now) : existing.expiresAt();
    var post =
        new Post(
            existing.id(),
            existing.ownerAccountId(),
            existing.domain(),
            valid.side(),
            valid.title(),
            valid.description(),
            valid.location(),
            valid.eventDate(),
            valid.dateFrom(),
            valid.dateTo(),
            existing.status(),
            expiresAt,
            existing.boostedUntil(),
            valid.attributes(),
            existing.createdAt(),
            now);
    if (valid.doc() != null) {
      repository.saveWithDocHash(post, docHash(post, valid));
      return;
    }
    // The stored hash was made for the old category; without a new number it no longer applies.
    if (!Objects.equals(existing.itemCategory(), post.itemCategory())) {
      repository.saveDroppingDocHash(post);
    } else {
      repository.save(post);
    }
  }

  /** The owner may only move a post between OPEN and RESOLVED. */
  public void setStatus(Viewer viewer, UUID id, PostStatus status) {
    if (status != PostStatus.OPEN && status != PostStatus.RESOLVED) {
      throw new PostRejected("status", "invalid");
    }
    var post = editable(viewer, id);
    repository.save(post.withStatus(status, now()));
  }

  /** Thirty more days from now; a purpose post ends with its dates and cannot be renewed. */
  public void renew(Viewer viewer, UUID id) {
    var post = editable(viewer, id);
    if (post.domain() == PostDomain.PURPOSE) {
      throw new PostRefused(PostRefused.Kind.CONFLICT, "not_renewable");
    }
    var now = now();
    repository.save(post.withExpiry(now.plus(LIFETIME), now));
  }

  public void delete(Viewer viewer, UUID id) {
    owned(viewer, id);
    repository.delete(id);
  }

  /** Empty when the post does not exist or is hidden from this reader. */
  public Optional<PostView> publicView(UUID id, Optional<Viewer> viewer) {
    var now = now();
    return repository
        .findById(id)
        .flatMap(
            post -> {
              var mine = viewer.map(v -> post.ownedBy(v.accountId())).orElse(false);
              if (post.status() == PostStatus.HIDDEN && !mine) {
                return Optional.empty();
              }
              return Optional.of(view(post, mine, now));
            });
  }

  public Page<PostSummary> list(ListRequest request) {
    String province = null;
    if (request.province() != null && !request.province().isBlank()) {
      province =
          validator
              .newProvinceOf(request.province().strip())
              .orElseThrow(() -> new PostRejected("province", "unknown"));
    }
    var after =
        request.cursor() == null || request.cursor().isBlank()
            ? null
            : PostCursor.decode(request.cursor());
    var limit = request.limit() == null ? DEFAULT_LIMIT : Math.clamp(request.limit(), 1, MAX_LIMIT);
    var now = now();
    var rows =
        repository.list(
            new PostQuery(request.domain(), request.side(), province, after, limit + 1, now));
    var page = rows.size() > limit ? rows.subList(0, limit) : rows;
    var next = rows.size() > limit ? PostCursor.of(page.getLast()).encode() : null;
    return new Page<>(page.stream().map(p -> summary(p, now)).toList(), next);
  }

  public List<PostSummary> mine(Viewer viewer) {
    var now = now();
    return repository.findByOwner(viewer.accountId()).stream().map(p -> summary(p, now)).toList();
  }

  // ---- helpers ----

  private FindProfile profile(Viewer viewer) {
    return profiles
        .get(viewer.accountId())
        .orElseThrow(() -> new PostRefused(PostRefused.Kind.FORBIDDEN, "profile_missing"));
  }

  private void checkAge(FindProfile profile, PostDraft valid) {
    var kind = validator.purposeKind(valid);
    if (!AgePolicy.mayPost(profile, valid.domain(), kind, Year.from(today()))) {
      throw new PostRefused(PostRefused.Kind.FORBIDDEN, "age_restricted");
    }
  }

  private Post owned(Viewer viewer, UUID id) {
    return repository
        .findById(id)
        .filter(p -> p.ownedBy(viewer.accountId()))
        .orElseThrow(() -> new PostRefused(PostRefused.Kind.NOT_FOUND, "not_found"));
  }

  /** Owned and not hidden by moderation. */
  private Post editable(Viewer viewer, UUID id) {
    var post = owned(viewer, id);
    if (post.status() == PostStatus.HIDDEN) {
      throw new PostRefused(PostRefused.Kind.CONFLICT, "post_hidden");
    }
    return post;
  }

  private PostDocHash docHash(Post post, PostDraft valid) {
    var category = post.itemCategory();
    return new PostDocHash(category, hasher.hash(category, valid.doc()));
  }

  /** Purpose posts end at local midnight after their last day; the others live 30 days. */
  private static Instant expiry(PostDraft valid, Instant now) {
    if (valid.domain() == PostDomain.PURPOSE) {
      return valid.dateTo().plusDays(1).atStartOfDay(ProfileService.ZONE).toInstant();
    }
    return now.plus(LIFETIME);
  }

  private PostView view(Post post, boolean mine, Instant now) {
    var location = mine ? post.location() : post.location().rounded();
    return new PostView(
        post.id(),
        post.domain(),
        post.side(),
        post.title(),
        post.description(),
        location,
        post.eventDate(),
        post.dateFrom(),
        post.dateTo(),
        post.statusAt(now),
        post.expiresAt(),
        post.attributes(),
        images.list(post.id()),
        mine,
        post.createdAt());
  }

  private static PostSummary summary(Post post, Instant now) {
    return new PostSummary(
        post.id(),
        post.domain(),
        post.side(),
        post.title(),
        post.location().provinceNew(),
        post.statusAt(now),
        post.createdAt(),
        null);
  }

  private LocalDate today() {
    return LocalDate.now(clock.withZone(ProfileService.ZONE));
  }

  /** Microseconds, as Postgres stores them, so list cursors compare equal after a round trip. */
  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }
}
