package dev.platform.findsvc.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.findsvc.application.PostService;
import dev.platform.findsvc.domain.Viewer;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.Side;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PostController {

  private final PostService posts;

  public PostController(PostService posts) {
    this.posts = posts;
  }

  public record Created(UUID id) {}

  public record StatusRequest(PostStatus status) {}

  public record PageResponse(
      List<PostSummaryResponse> items, @JsonProperty("next_cursor") String nextCursor) {}

  @PostMapping("/find/posts")
  ResponseEntity<Created> create(Viewer viewer, @RequestBody PostRequest body) {
    var id = posts.create(viewer, body.toDraft());
    return ResponseEntity.created(URI.create("/find/posts/" + id)).body(new Created(id));
  }

  @GetMapping("/find/posts/{id}")
  PostViewResponse get(@PathVariable UUID id, Optional<Viewer> viewer) {
    return posts
        .publicView(id, viewer)
        .map(PostViewResponse::of)
        .orElseThrow(() -> new FindProblem(HttpStatus.NOT_FOUND, "not_found"));
  }

  @PutMapping("/find/posts/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void replace(Viewer viewer, @PathVariable UUID id, @RequestBody PostRequest body) {
    posts.replace(viewer, id, body.toDraft());
  }

  @PostMapping("/find/posts/{id}/status")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void status(Viewer viewer, @PathVariable UUID id, @RequestBody StatusRequest body) {
    posts.setStatus(viewer, id, body.status());
  }

  @PostMapping("/find/posts/{id}/renew")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void renew(Viewer viewer, @PathVariable UUID id) {
    posts.renew(viewer, id);
  }

  @DeleteMapping("/find/posts/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(Viewer viewer, @PathVariable UUID id) {
    posts.delete(viewer, id);
  }

  @GetMapping("/find/posts")
  PageResponse list(
      @RequestParam(required = false) PostDomain domain,
      @RequestParam(required = false) Side side,
      @RequestParam(required = false) String province,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer limit) {
    var page = posts.list(new PostService.ListRequest(domain, side, province, cursor, limit));
    return new PageResponse(
        page.items().stream().map(PostSummaryResponse::of).toList(), page.nextCursor());
  }

  @GetMapping("/find/me/posts")
  PageResponse mine(Viewer viewer) {
    return new PageResponse(
        posts.mine(viewer).stream().map(PostSummaryResponse::of).toList(), null);
  }
}
