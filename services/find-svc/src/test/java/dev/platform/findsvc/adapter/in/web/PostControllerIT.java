package dev.platform.findsvc.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import dev.platform.findsvc.application.port.IdentityPort;
import dev.platform.findsvc.application.port.IdentityUnavailable;
import dev.platform.findsvc.application.port.PostRepository;
import dev.platform.findsvc.domain.Viewer;
import dev.platform.findsvc.domain.post.Location;
import dev.platform.findsvc.domain.post.PetAttrs;
import dev.platform.findsvc.domain.post.Post;
import dev.platform.findsvc.domain.post.PostDomain;
import dev.platform.findsvc.domain.post.PostStatus;
import dev.platform.findsvc.domain.post.Side;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Posts over real HTTP and Postgres; identity-svc is stubbed. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "find.doc-pepper=test-pepper")
class PostControllerIT {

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
          send(
              "PUT",
              "/find/me/profile",
              token,
              "{\"gender\":\"FEMALE\",\"birth_year\":1995,\"consent\":true}");
      assertThat(res.statusCode()).isEqualTo(200);
    }
  }

  private HttpResponse<String> send(String method, String path, String token, String body)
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

  private static String today() {
    return LocalDate.now(ZONE).toString();
  }

  private static String documentPost() {
    return """
        {"domain":"LOST_ITEM","side":"LOST","description":"Mất căn cước gần hồ",
         "location":{"province_new":"ha-noi","ward":"Phường Hoàn Kiếm",
                     "landmarks":["Hồ Gươm"],"lat":21.0285,"lng":105.8048},
         "event_date":"%s",
         "attributes":{"category":"doc.national_id","color":"xanh"},
         "doc_number":"001 092-001.234","doc_holder_name":"Nguyễn Văn Bảo"}
        """
        .formatted(today());
  }

  @Test
  void a_document_post_never_exposes_or_logs_its_number() throws Exception {
    var root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    var appender = new ListAppender<ILoggingEvent>();
    appender.start();
    var level = root.getLevel();
    root.addAppender(appender);
    root.setLevel(Level.DEBUG);
    HttpResponse<String> created;
    try {
      created = send("POST", "/find/posts", "owner", documentPost());
    } finally {
      root.setLevel(level);
      root.detachAppender(appender);
    }
    assertThat(created.statusCode()).isEqualTo(201);
    var id = JSON.readTree(created.body()).get("id").asString();
    assertThat(created.headers().firstValue("Location")).hasValue("/find/posts/" + id);

    var logs = new StringBuilder();
    for (var e : appender.list) {
      logs.append(e.getFormattedMessage()).append('\n');
      if (e.getThrowableProxy() != null) {
        logs.append(e.getThrowableProxy().getMessage()).append('\n');
      }
    }
    // Not vacuous: Spring logs the bound request body at DEBUG, and it was captured.
    assertThat(logs.toString()).contains("PostRequest[domain=LOST_ITEM");
    assertThat(logs.toString())
        .doesNotContain("001092001234")
        .doesNotContain("092-001")
        .doesNotContain("Văn Bảo");

    var anonymous = send("GET", "/find/posts/" + id, null, null);
    assertThat(anonymous.statusCode()).isEqualTo(200);
    var body = anonymous.body();
    assertThat(body)
        .doesNotContain("owner_account_id")
        .doesNotContain("doc_")
        .doesNotContain("hash")
        .doesNotContain("092")
        .doesNotContain(owner.toString());
    var view = JSON.readTree(body);
    assertThat(view.get("domain").asString()).isEqualTo("LOST_ITEM");
    assertThat(view.get("title").asString()).isEqualTo("Mất căn cước công dân ở Hà Nội");
    assertThat(view.get("location").get("lat").asDouble()).isEqualTo(21.03);
    assertThat(view.get("location").get("lng").asDouble()).isEqualTo(105.805);
    assertThat(view.get("location").get("landmarks").get(0).asString()).isEqualTo("Hồ Gươm");
    assertThat(view.get("attributes").get("category").asString()).isEqualTo("doc.national_id");
    assertThat(view.get("attributes").has("brand")).isFalse();
    assertThat(view.get("images").isArray()).isTrue();
    assertThat(view.get("images")).isEmpty();
    assertThat(view.get("mine").asBoolean()).isFalse();
    assertThat(view.get("status").asString()).isEqualTo("OPEN");
    assertThat(view.has("expires_at")).isTrue();
    assertThat(view.get("event_date").asString()).isEqualTo(today());

    var mine = JSON.readTree(send("GET", "/find/posts/" + id, "owner", null).body());
    assertThat(mine.get("mine").asBoolean()).isTrue();
    assertThat(mine.get("location").get("lat").asDouble()).isEqualTo(21.0285);
    assertThat(mine.toString()).doesNotContain("092");

    var postRow =
        jdbc.queryForObject(
            "SELECT row_to_json(p)::text FROM post p WHERE id = ?::uuid", String.class, id);
    assertThat(postRow).doesNotContain("092").doesNotContain("Bảo").doesNotContain("Bao");
    var hash =
        jdbc.queryForMap(
            "SELECT category, number_hash, name_hash FROM post_doc_hash WHERE post_id = ?::uuid",
            id);
    assertThat(hash.get("category")).isEqualTo("doc.national_id");
    assertThat((byte[]) hash.get("number_hash")).hasSize(32);
    assertThat((byte[]) hash.get("name_hash")).hasSize(32);
  }

  /** The four bodies scripts/smoke-find.sh posts (dates filled in). */
  @Test
  void the_smoke_script_bodies_are_accepted() throws Exception {
    var loc = "{\"province_new\":\"ha-noi\",\"ward\":\"Cầu Giấy\"}";
    var yesterday = LocalDate.now(ZONE).minusDays(1);
    var from = LocalDate.now(ZONE).plusDays(3);
    var to = LocalDate.now(ZONE).plusDays(5);
    var moveIn = LocalDate.now(ZONE).plusDays(20);
    var bodies =
        List.of(
            "{\"domain\":\"LOST_ITEM\",\"side\":\"LOST\",\"location\":"
                + loc
                + ",\"event_date\":\""
                + yesterday
                + "\",\"attributes\":{\"category\":\"doc.national_id\",\"color\":\"xanh\"},"
                + "\"doc_number\":\"001092001234\",\"doc_holder_name\":\"Nguyen Van A\"}",
            "{\"domain\":\"PET\",\"side\":\"LOST\",\"location\":"
                + loc
                + ",\"event_date\":\""
                + yesterday
                + "\",\"attributes\":{\"species\":\"dog\",\"breed\":\"dog.poodle\","
                + "\"collar\":true}}",
            "{\"domain\":\"PURPOSE\",\"side\":\"SEEK\",\"location\":"
                + loc
                + ",\"date_from\":\""
                + from
                + "\",\"date_to\":\""
                + to
                + "\",\"attributes\":{\"topic\":\"travel.trip\",\"people_needed\":3}}",
            "{\"domain\":\"ROOMMATE\",\"side\":\"SEEK\",\"location\":"
                + loc
                + ",\"attributes\":{\"areas\":[\"Cầu Giấy\"],\"want_gender\":\"ANY\","
                + "\"budget_min\":0,\"budget_max\":4000000,\"move_in_date\":\""
                + moveIn
                + "\",\"has_room\":false}}");
    for (var body : bodies) {
      var res = send("POST", "/find/posts", "owner", body);
      assertThat(res.statusCode()).as(res.body()).isEqualTo(201);
    }
  }

  @Test
  void create_update_status_renew_and_delete_round_trip() throws Exception {
    var created =
        send(
            "POST",
            "/find/posts",
            "owner",
            """
            {"domain":"ROOMMATE","side":"SEEK","title":"Tìm bạn nữ ở ghép",
             "location":{"province_new":"phu-tho","province_old":"vinh-phuc"},
             "attributes":{"areas":["Phúc Yên"],"want_gender":"FEMALE","budget_min":1500000,
               "budget_max":3000000,"move_in_date":"%s","has_room":true,"cleanliness":4,
               "schedule":"EARLY","smoking":"INTOLERANT","pets":"NO"}}
            """
                .formatted(today()));
    assertThat(created.statusCode()).isEqualTo(201);
    var id = JSON.readTree(created.body()).get("id").asString();

    var view = JSON.readTree(send("GET", "/find/posts/" + id, null, null).body());
    assertThat(view.get("location").get("province_old").asString()).isEqualTo("vinh-phuc");
    assertThat(view.get("location").has("lat")).isFalse();
    assertThat(view.get("attributes").get("want_gender").asString()).isEqualTo("FEMALE");
    assertThat(view.get("attributes").get("move_in_date").asString()).isEqualTo(today());

    var replaced =
        send(
            "PUT",
            "/find/posts/" + id,
            "owner",
            """
            {"domain":"ROOMMATE","side":"SEEK",
             "location":{"province_new":"phu-tho"},
             "attributes":{"areas":["Vĩnh Yên"],"want_gender":"ANY","budget_min":0,
               "budget_max":2000000,"move_in_date":"%s","has_room":false}}
            """
                .formatted(today()));
    assertThat(replaced.statusCode()).isEqualTo(204);
    assertThat(send("PUT", "/find/posts/" + id, "other", documentPost()).statusCode())
        .isEqualTo(404);
    view = JSON.readTree(send("GET", "/find/posts/" + id, null, null).body());
    assertThat(view.get("title").asString()).isEqualTo("Tìm phòng ở ghép ở Phú Thọ");

    assertThat(
            send("POST", "/find/posts/" + id + "/status", "owner", "{\"status\":\"RESOLVED\"}")
                .statusCode())
        .isEqualTo(204);
    assertThat(send("POST", "/find/posts/" + id + "/renew", "owner", null).statusCode())
        .isEqualTo(204);
    var mine = JSON.readTree(send("GET", "/find/me/posts", "owner", null).body());
    var summary = findItem(mine.get("items"), id);
    assertThat(summary.get("status").asString()).isEqualTo("RESOLVED");
    assertThat(summary.get("province_new").asString()).isEqualTo("phu-tho");
    assertThat(summary.has("created_at")).isTrue();

    assertThat(send("DELETE", "/find/posts/" + id, "other", null).statusCode()).isEqualTo(404);
    assertThat(send("DELETE", "/find/posts/" + id, "owner", null).statusCode()).isEqualTo(204);
    assertThat(send("GET", "/find/posts/" + id, null, null).statusCode()).isEqualTo(404);
  }

  private static JsonNode findItem(JsonNode items, String id) {
    for (var item : items) {
      if (item.get("id").asString().equals(id)) {
        return item;
      }
    }
    throw new AssertionError("no item " + id + " in " + items);
  }

  @Test
  void invalid_drafts_are_400_with_field_errors_and_writes_need_a_token() throws Exception {
    var res =
        send(
            "POST",
            "/find/posts",
            "owner",
            """
            {"domain":"PET","side":"SEEK","location":{"province_new":"atlantis"},
             "attributes":{"species":"dog","breed":"corgi lai"}}
            """);

    assertThat(res.statusCode()).isEqualTo(400);
    assertThat(res.headers().firstValue("content-type").orElse(""))
        .startsWith("application/problem+json");
    var problem = JSON.readTree(res.body());
    assertThat(problem.has("trace_id")).isTrue();
    var errors = new ArrayList<String>();
    problem
        .get("errors")
        .forEach(e -> errors.add(e.get("field").asString() + "=" + e.get("reason").asString()));
    assertThat(errors)
        .contains(
            "side=invalid",
            "location.province_new=unknown",
            "attributes.breed=unknown_breed",
            "event_date=required");

    var docOnWallet =
        send("POST", "/find/posts", "owner", documentPost().replace("doc.national_id", "wallet"));
    assertThat(docOnWallet.statusCode()).isEqualTo(400);
    assertThat(JSON.readTree(docOnWallet.body()).get("reason").asString())
        .isEqualTo("doc_number_not_allowed");
    assertThat(docOnWallet.body()).doesNotContain("092");

    assertThat(send("POST", "/find/posts", null, documentPost()).statusCode()).isEqualTo(401);
    assertThat(send("GET", "/find/me/posts", null, null).statusCode()).isEqualTo(401);
    assertThat(send("GET", "/find/posts/" + UUID.randomUUID(), null, null).statusCode())
        .isEqualTo(404);
    assertThat(send("GET", "/find/posts?cursor=zz", null, null).statusCode()).isEqualTo(400);
  }

  @Test
  void the_list_pages_25_posts_over_two_pages_without_duplicates() throws Exception {
    var now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    var ids = new HashSet<String>();
    for (int i = 0; i < 25; i++) {
      var created = now.minusSeconds(i / 2); // pairs share created_at: id breaks the tie
      var post = pet(UUID.randomUUID(), "ca-mau", created, created.plus(Duration.ofDays(30)));
      posts.save(post);
      ids.add(post.id().toString());
    }

    var seen = new ArrayList<String>();
    var first =
        JSON.readTree(send("GET", "/find/posts?domain=PET&province=ca-mau", null, null).body());
    first.get("items").forEach(i -> seen.add(i.get("id").asString()));
    assertThat(first.get("items")).hasSize(20);
    var cursor = first.get("next_cursor").asString();

    var second =
        JSON.readTree(
            send("GET", "/find/posts?domain=PET&province=ca-mau&cursor=" + cursor, null, null)
                .body());
    second.get("items").forEach(i -> seen.add(i.get("id").asString()));
    assertThat(second.get("items")).hasSize(5);
    assertThat(second.has("next_cursor")).isFalse();
    assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(ids);

    var item = first.get("items").get(0);
    assertThat(item.get("domain").asString()).isEqualTo("PET");
    assertThat(item.get("side").asString()).isEqualTo("LOST");
    assertThat(item.get("province_new").asString()).isEqualTo("ca-mau");
    assertThat(item.has("owner_account_id")).isFalse();

    var limited =
        JSON.readTree(send("GET", "/find/posts?province=ca-mau&limit=500", null, null).body());
    assertThat(limited.get("items")).hasSize(25);
  }

  @Test
  void an_expired_post_is_not_listed_and_reads_as_expired() throws Exception {
    var now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    var expired =
        pet(UUID.randomUUID(), "an-giang", now.minus(Duration.ofDays(31)), now.minusSeconds(60));
    var fresh = pet(UUID.randomUUID(), "an-giang", now, now.plus(Duration.ofDays(30)));
    posts.save(expired);
    posts.save(fresh);

    var page = JSON.readTree(send("GET", "/find/posts?province=an-giang", null, null).body());

    assertThat(page.get("items")).hasSize(1);
    assertThat(page.get("items").get(0).get("id").asString()).isEqualTo(fresh.id().toString());
    var view = JSON.readTree(send("GET", "/find/posts/" + expired.id(), null, null).body());
    assertThat(view.get("status").asString()).isEqualTo("EXPIRED");
  }

  @Test
  void a_public_read_falls_back_to_anonymous_when_identity_is_down_but_writes_answer_503()
      throws Exception {
    when(identity.resolve("down"))
        .thenThrow(new IdentityUnavailable("identity-svc answered 500", null));
    var id =
        JSON.readTree(send("POST", "/find/posts", "owner", documentPost()).body())
            .get("id")
            .asString();

    var res = send("GET", "/find/posts/" + id, "down", null);

    assertThat(res.statusCode()).isEqualTo(200);
    var view = JSON.readTree(res.body());
    assertThat(view.get("mine").asBoolean()).isFalse();
    assertThat(view.get("location").get("lat").asDouble()).isEqualTo(21.03);
    assertThat(send("POST", "/find/posts", "down", documentPost()).statusCode()).isEqualTo(503);
    assertThat(send("GET", "/find/me/posts", "down", null).statusCode()).isEqualTo(503);
  }

  @Test
  void stored_attrs_with_an_unknown_key_still_read() throws Exception {
    var post =
        pet(UUID.randomUUID(), "lam-dong", Instant.now(), Instant.now().plus(Duration.ofDays(30)));
    posts.save(post);
    jdbc.update(
        "UPDATE post SET attrs = attrs || '{\"added_later\":\"x\"}'::jsonb WHERE id = ?",
        post.id());

    var res = send("GET", "/find/posts/" + post.id(), null, null);

    assertThat(res.statusCode()).isEqualTo(200);
    assertThat(JSON.readTree(res.body()).get("attributes").get("species").asString())
        .isEqualTo("dog");
  }

  @Test
  void a_request_with_an_unknown_attribute_key_is_400() throws Exception {
    var res =
        send(
            "POST",
            "/find/posts",
            "owner",
            documentPost().replace("\"color\":\"xanh\"", "\"colour\":\"xanh\""));

    assertThat(res.statusCode()).isEqualTo(400);
    assertThat(JSON.readTree(res.body()).get("errors").get(0).get("field").asString())
        .isEqualTo("attributes");
  }

  @Test
  void changing_a_document_category_without_a_new_number_drops_the_hash() throws Exception {
    var id =
        JSON.readTree(send("POST", "/find/posts", "owner", documentPost()).body())
            .get("id")
            .asString();
    var hashes = "SELECT count(*) FROM post_doc_hash WHERE post_id = ?::uuid";
    assertThat(jdbc.queryForObject(hashes, Long.class, id)).isEqualTo(1);

    var passport =
        documentPost()
            .replace("doc.national_id", "doc.passport")
            .replaceAll(",\\s*\"doc_number\".*\"Nguyễn Văn Bảo\"", "");
    assertThat(send("PUT", "/find/posts/" + id, "owner", passport).statusCode()).isEqualTo(204);

    assertThat(jdbc.queryForObject(hashes, Long.class, id)).isZero();
    var view = JSON.readTree(send("GET", "/find/posts/" + id, null, null).body());
    assertThat(view.get("attributes").get("category").asString()).isEqualTo("doc.passport");
  }

  private Post pet(UUID id, String province, Instant createdAt, Instant expiresAt) {
    return new Post(
        id,
        owner,
        PostDomain.PET,
        Side.LOST,
        "Lạc chó",
        null,
        new Location(province, null, null, List.of(), null, null),
        LocalDate.now(ZONE),
        null,
        null,
        PostStatus.OPEN,
        expiresAt,
        null,
        new PetAttrs("dog", null, null, null, null, null),
        createdAt,
        createdAt);
  }
}
