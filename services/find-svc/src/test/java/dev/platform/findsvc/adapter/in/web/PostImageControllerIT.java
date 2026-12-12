package dev.platform.findsvc.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import dev.platform.findsvc.application.port.IdentityPort;
import dev.platform.findsvc.application.port.PostRepository;
import dev.platform.findsvc.domain.Viewer;
import dev.platform.findsvc.domain.post.PostStatus;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** Post images over real HTTP and Postgres; identity-svc is stubbed. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "find.doc-pepper=test-pepper",
      "spring.servlet.multipart.max-file-size=1MB",
      "spring.servlet.multipart.max-request-size=1100KB"
    })
class PostImageControllerIT {

  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final JsonMapper JSON = JsonMapper.shared();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    POSTGRES.start();
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @LocalServerPort int port;
  @Autowired PostRepository posts;
  @Autowired JdbcTemplate jdbc;
  @MockitoBean IdentityPort identity;

  final UUID owner = UUID.randomUUID();
  final UUID other = UUID.randomUUID();

  @BeforeEach
  void accounts() throws Exception {
    when(identity.resolve("owner")).thenReturn(Optional.of(new Viewer(owner)));
    when(identity.resolve("other")).thenReturn(Optional.of(new Viewer(other)));
    for (var token : List.of("owner", "other")) {
      var res =
          json(
              "PUT",
              "/find/me/profile",
              token,
              "{\"gender\":\"FEMALE\",\"birth_year\":1995,\"consent\":true}");
      assertThat(res.statusCode()).isEqualTo(200);
    }
  }

  private HttpResponse<byte[]> raw(HttpRequest.Builder request) throws Exception {
    return HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .build()
        .send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
  }

  private HttpResponse<String> json(String method, String path, String token, String body)
      throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (body != null) {
      request.header("Content-Type", "application/json");
    }
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<byte[]> upload(String postId, String token, byte[] file) throws Exception {
    var boundary = "----find" + UUID.randomUUID();
    var out = new ByteArrayOutputStream();
    out.writeBytes(
        ("--"
                + boundary
                + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"x.jpg\""
                + "\r\nContent-Type: image/jpeg\r\n\r\n")
            .getBytes(StandardCharsets.US_ASCII));
    out.writeBytes(file);
    out.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
    var request =
        HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/find/posts/" + postId + "/images"))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return raw(request);
  }

  private HttpResponse<byte[]> get(String path, String token) throws Exception {
    var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return raw(request);
  }

  private static byte[] jpeg() throws Exception {
    var image = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
    var g = image.createGraphics();
    g.setColor(Color.GREEN);
    g.fillRect(0, 0, 300, 200);
    g.dispose();
    var out = new ByteArrayOutputStream();
    ImageIO.write(image, "jpg", out);
    return out.toByteArray();
  }

  private String createPost(String attributes) throws Exception {
    var domain = attributes.contains("species") ? "PET" : "LOST_ITEM";
    var res =
        json(
            "POST",
            "/find/posts",
            "owner",
            """
            {"domain":"%s","side":"LOST","description":"Mất gần hồ",
             "location":{"province_new":"ha-noi","lat":21.0285,"lng":105.8048},
             "event_date":"%s","attributes":%s}
            """
                .formatted(domain, LocalDate.now(ZONE), attributes));
    assertThat(res.statusCode()).as(res.body()).isEqualTo(201);
    return JSON.readTree(res.body()).get("id").asString();
  }

  private String petPost() throws Exception {
    return createPost("{\"species\":\"dog\"}");
  }

  private String imageId(HttpResponse<byte[]> res) throws Exception {
    return JSON.readTree(res.body()).get("id").asString();
  }

  @Test
  void an_owner_uploads_and_anyone_reads_a_stripped_jpeg_with_a_public_cache_header()
      throws Exception {
    var post = petPost();

    var created = upload(post, "owner", jpeg());

    assertThat(created.statusCode()).isEqualTo(201);
    var image = imageId(created);
    var view = JSON.readTree(json("GET", "/find/posts/" + post, null, null).body());
    assertThat(view.get("images")).hasSize(1);
    assertThat(view.get("images").get(0).get("id").asString()).isEqualTo(image);

    var res = get("/find/images/" + image, null);
    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(res.headers().firstValue("Content-Type")).hasValue("image/jpeg");
    assertThat(res.headers().firstValue("Cache-Control"))
        .hasValue("public, max-age=86400, immutable");
    assertThat(res.body()[0] & 0xFF).isEqualTo(0xFF);
    assertThat(res.body()[1] & 0xFF).isEqualTo(0xD8);
  }

  @Test
  void the_fifth_image_is_a_conflict() throws Exception {
    var post = petPost();
    for (int i = 0; i < 4; i++) {
      assertThat(upload(post, "owner", jpeg()).statusCode()).isEqualTo(201);
    }

    var fifth = upload(post, "owner", jpeg());

    assertThat(fifth.statusCode()).isEqualTo(409);
    assertThat(JSON.readTree(fifth.body()).get("reason").asString()).isEqualTo("too_many_images");
  }

  @Test
  void a_document_category_post_takes_no_images() throws Exception {
    var post = createPost("{\"category\":\"doc.national_id\"}");

    var res = upload(post, "owner", jpeg());

    assertThat(res.statusCode()).isEqualTo(422);
    assertThat(JSON.readTree(res.body()).get("reason").asString()).isEqualTo("images_not_allowed");
  }

  @Test
  void a_non_owner_and_an_anonymous_caller_cannot_upload() throws Exception {
    var post = petPost();

    assertThat(upload(post, "other", jpeg()).statusCode()).isEqualTo(404);
    assertThat(upload(post, null, jpeg()).statusCode()).isEqualTo(401);
  }

  @Test
  void a_pdf_is_415_and_a_bad_image_is_422_with_reasons() throws Exception {
    var post = petPost();

    var pdf =
        upload(post, "owner", "%PDF-1.4\n1 0 obj\nendobj\n".getBytes(StandardCharsets.US_ASCII));
    var broken = upload(post, "owner", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 1});

    assertThat(pdf.statusCode()).isEqualTo(415);
    assertThat(JSON.readTree(pdf.body()).get("reason").asString()).isEqualTo("unsupported_type");
    assertThat(broken.statusCode()).isEqualTo(422);
    assertThat(JSON.readTree(broken.body()).get("reason").asString()).isEqualTo("unreadable");
  }

  @Test
  // Limits are lowered to 1 MB here: Tomcat aborts the connection of a request far above the
  // limit (its swallow limit is 2 MB), which a client sees as a reset rather than the 413.
  void an_oversized_upload_is_413_too_large() throws Exception {
    var post = petPost();
    var big = new byte[1536 * 1024];
    big[0] = (byte) 0xFF;
    big[1] = (byte) 0xD8;
    big[2] = (byte) 0xFF;

    var res = upload(post, "owner", big);

    assertThat(res.statusCode()).isEqualTo(413);
    assertThat(JSON.readTree(res.body()).get("reason").asString()).isEqualTo("too_large");
  }

  @Test
  void a_hidden_post_or_a_deleted_post_serves_no_image() throws Exception {
    var post = petPost();
    var image = imageId(upload(post, "owner", jpeg()));
    assertThat(get("/find/images/" + image, null).statusCode()).isEqualTo(200);

    var stored = posts.findById(UUID.fromString(post)).orElseThrow();
    posts.save(stored.withStatus(PostStatus.HIDDEN, Instant.now()));
    assertThat(get("/find/images/" + image, null).statusCode()).isEqualTo(404);
    assertThat(get("/find/images/" + image, "owner").statusCode()).isEqualTo(404);

    posts.save(stored);
    assertThat(get("/find/images/" + image, null).statusCode()).isEqualTo(200);
    assertThat(json("DELETE", "/find/posts/" + post, "owner", null).statusCode()).isEqualTo(204);
    assertThat(get("/find/images/" + image, null).statusCode()).isEqualTo(404);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM post_image WHERE id = ?::uuid", Long.class, image))
        .isZero();
  }

  @Test
  void delete_is_owner_only_and_keeps_the_remaining_order() throws Exception {
    var post = petPost();
    var first = imageId(upload(post, "owner", jpeg()));
    var second = imageId(upload(post, "owner", jpeg()));

    var foreign = json("DELETE", "/find/posts/" + post + "/images/" + first, "other", null);
    var done = json("DELETE", "/find/posts/" + post + "/images/" + first, "owner", null);
    var again = json("DELETE", "/find/posts/" + post + "/images/" + first, "owner", null);

    assertThat(foreign.statusCode()).isEqualTo(404);
    assertThat(done.statusCode()).isEqualTo(204);
    assertThat(again.statusCode()).isEqualTo(404);
    var view = JSON.readTree(json("GET", "/find/posts/" + post, null, null).body());
    assertThat(view.get("images")).hasSize(1);
    assertThat(view.get("images").get(0).get("id").asString()).isEqualTo(second);
    assertThat(upload(post, "owner", jpeg()).statusCode()).isEqualTo(201);
  }
}
