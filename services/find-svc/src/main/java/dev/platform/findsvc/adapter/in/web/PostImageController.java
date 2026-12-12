package dev.platform.findsvc.adapter.in.web;

import dev.platform.findsvc.application.ImageService;
import dev.platform.findsvc.domain.Viewer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class PostImageController {

  private final ImageService images;

  public PostImageController(ImageService images) {
    this.images = images;
  }

  public record Created(UUID id) {}

  @PostMapping("/find/posts/{id}/images")
  ResponseEntity<Created> upload(
      Viewer viewer, @PathVariable UUID id, @RequestParam("file") MultipartFile file) {
    byte[] bytes;
    try {
      bytes = file.getBytes();
    } catch (IOException e) {
      throw new UncheckedIOException("upload unreadable", e);
    }
    var imageId = images.add(viewer, id, bytes);
    return ResponseEntity.created(URI.create("/find/images/" + imageId)).body(new Created(imageId));
  }

  @DeleteMapping("/find/posts/{id}/images/{imageId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(Viewer viewer, @PathVariable UUID id, @PathVariable UUID imageId) {
    images.delete(viewer, id, imageId);
  }

  @GetMapping("/find/images/{imageId}")
  ResponseEntity<byte[]> get(@PathVariable UUID imageId) {
    var jpeg =
        images
            .content(imageId)
            .orElseThrow(() -> new FindProblem(HttpStatus.NOT_FOUND, "not_found"));
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_JPEG)
        .header(HttpHeaders.CACHE_CONTROL, "public, max-age=86400, immutable")
        .body(jpeg);
  }
}
