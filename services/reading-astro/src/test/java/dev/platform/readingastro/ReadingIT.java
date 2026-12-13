package dev.platform.readingastro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.platform.reading.core.adapter.out.knowledge.ImportResult;
import dev.platform.reading.core.adapter.out.knowledge.JsonlKnowledgeImporter;
import dev.platform.reading.core.adapter.out.knowledge.KnowledgeImportException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReadingIT {
  private static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer("postgres:17-alpine").withStartupTimeout(Duration.ofMinutes(3));
  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final JsonMapper JSON = JsonMapper.shared();
  private static final String INTERNAL = "reading-astro-integration-test";
  private static final Path CORPUS = Path.of("../../knowledge/astro").toAbsolutePath().normalize();
  private static final ConcurrentHashMap<UUID, Integer> CONSUMES = new ConcurrentHashMap<>();
  private static final ConcurrentHashMap<UUID, Integer> REFUNDS = new ConcurrentHashMap<>();
  private static final HttpServer UPSTREAM = startUpstream();

  @LocalServerPort int port;
  @Autowired JsonlKnowledgeImporter importer;
  @Autowired JdbcTemplate jdbc;

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    POSTGRES.start();
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("identity-svc.url", ReadingIT::upstreamUrl);
    registry.add("astro-chart-svc.url", ReadingIT::upstreamUrl);
    registry.add("platform.internal-token", () -> INTERNAL);
    registry.add("knowledge.dir", CORPUS::toString);
    // check knowledge_meta.version on every lookup, so a test can stand in for another pod's import
    registry.add("knowledge.refresh-interval", () -> "PT0S");
    registry.add("qa.enabled", () -> true);
    registry.add("qa.provider", () -> "fake");
    registry.add("qa.enc-key", () -> "bG9jYWwtdGVzdC1hc3Ryby1xYS0wMTIzNDU2Nzg5MDE=");
    registry.add("qa.jobs-enabled", () -> false);
  }

  @AfterAll
  static void stopUpstream() {
    UPSTREAM.stop(0);
  }

  @Test
  void natal_matches_corpus_and_does_not_return_birth_metadata() throws Exception {
    var response = reading("basic", "{\"lang\":\"vi\"}", "known", INTERNAL);
    assertThat(response.statusCode()).isEqualTo(200);
    var result = JSON.readTree(response.body());
    assertThat(sectionIds(result))
        .containsExactly("opening", "sun", "moon", "planets", "angles", "houses", "aspects");
    assertThat(result.path("houseSystem").asString()).isEqualTo("whole-sign");
    assertThat(result.path("houseFallback").asString()).isEqualTo("whole-sign");
    var sun = find("astro:planet=Sun:sign=Aries");
    assertThat(result.path("sections").get(1).path("text").asString()).isEqualTo(sun);
    var sunItem = result.path("sections").get(1).path("items").get(0);
    assertThat(sunItem.path("kind").asString()).isEqualTo("planet-sign");
    assertThat(sunItem.path("body").asString()).isEqualTo("Sun");
    assertThat(sunItem.path("text").asString()).isEqualTo(sun);
    assertThat(sunItem.has("house")).isFalse();
    assertThat(response.body())
        .doesNotContain("1990-04-02", "68.82", "private-fixture", "source_ref");
    assertThat(reading("basic", "{\"lang\":\"vi\"}", "known", INTERNAL).body())
        .isEqualTo(response.body());
  }

  @Test
  void daily_unknown_time_uses_solar_houses_and_ingress() throws Exception {
    var response =
        reading(
            "today",
            """
        {"lang":"vi","date":"2026-12-03","viewerZone":"Asia/Ho_Chi_Minh"}
        """,
            "unknown",
            INTERNAL);
    assertThat(response.statusCode()).isEqualTo(200);
    var result = JSON.readTree(response.body());
    assertThat(sectionIds(result))
        .containsExactly(
            "opening", "moon-phase", "moon-sign", "moon-house", "moon-ingress", "transit-aspects");
    assertThat(result.path("moon").path("houseBasis").asString()).isEqualTo("solar");
    assertThat(result.path("moonIngress").path("at").asString()).isEqualTo("16:25");
    assertThat(result.path("notices").get(0).path("code").asString()).isEqualTo("solar-house");
    assertThat(result.path("sections").get(5).path("status").asString()).isEqualTo("limited");
    assertThat(result.path("sections").get(5).has("items")).isFalse();

    var unknown = reading("basic", "{\"lang\":\"vi\"}", "unknown", INTERNAL);
    assertThat(unknown.statusCode()).isEqualTo(200);
    var natal = JSON.readTree(unknown.body());
    assertThat(sectionIds(natal)).containsExactly("opening", "sun", "planets", "aspects");
    assertThat(natal.has("houseFallback")).isFalse();
    assertThat(natal.path("moonSignUncertain").asBoolean()).isTrue();
  }

  @Test
  void enforces_authentication_and_never_accepts_client_chart_data() throws Exception {
    problem(reading("basic", "{\"lang\":\"vi\"}", "known", "wrong"), 401);
    problem(reading("basic", "{\"lang\":\"vi\"}", null, INTERNAL), 401);
    problem(reading("basic", "{\"lang\":\"vi\"}", "invalid", INTERNAL), 401);
    problem(reading("basic", "{\"lang\":\"vi\"}", "missing", INTERNAL), 409);
    problem(reading("basic", "{\"lang\":\"vi\",\"birth\":{}}", "known", INTERNAL), 400);
    problem(reading("basic", "{\"lang\":\"en\"}", "known", INTERNAL), 400);
    problem(reading("basic", "{\"lang\":\"en\",\"lang\":\"vi\"}", "known", INTERNAL), 400);
    problem(
        reading(
            "today",
            "{\"lang\":\"vi\",\"date\":\"2026-02-30\",\"viewerZone\":\"UTC\"}",
            "known",
            INTERNAL),
        400);
    problem(
        reading(
            "today",
            "{\"lang\":\"vi\",\"date\":\"2026-02-28\",\"viewerZone\":\"+07:00\"}",
            "known",
            INTERNAL),
        400);
  }

  @Test
  void upstream_errors_and_timeouts_return_sanitized_problems() throws Exception {
    for (String state : new String[] {"malformed", "offline", "slow", "engine-invalid"}) {
      var response = reading("basic", "{\"lang\":\"vi\"}", state, INTERNAL);
      problem(response, 503);
      assertThat(response.body()).doesNotContain("private-fixture", "68.82");
    }
  }

  @Test
  void readiness_and_repeatable_import(@TempDir Path invalid) throws Exception {
    assertThat(get("/health/live").statusCode()).isEqualTo(200);
    assertThat(get("/health/ready").statusCode()).isEqualTo(200);
    Integer total = jdbc.queryForObject("select count(*) from knowledge", Integer.class);
    assertThat(total).isGreaterThanOrEqualTo(127);
    Long version = jdbc.queryForObject("select version from knowledge_meta", Long.class);
    assertThat(importer.importDir(CORPUS)).isEqualTo(new ImportResult(0, 0, total));
    Files.writeString(
        invalid.resolve("frames.jsonl"),
        """
        {"key":"astro:frame=test_only","school":"tropical-v1","lang":"vi","content":"test","source_ref":"original:frame","status":"approved"}
        {"key":"astro:aspect=Sun-square-Moon","school":"tropical-v1","lang":"vi","content":"test","source_ref":"test#p1","status":"approved"}
        """);
    assertThatThrownBy(() -> importer.importDir(invalid))
        .isInstanceOf(KnowledgeImportException.class);
    assertThat(jdbc.queryForObject("select count(*) from knowledge", Integer.class))
        .isEqualTo(total);
    assertThat(jdbc.queryForObject("select version from knowledge_meta", Long.class))
        .isEqualTo(version);
  }

  @Test
  void only_approved_knowledge_is_served() throws Exception {
    String key = "astro:planet=Sun:sign=Aries";
    try {
      for (String status : new String[] {"draft", "hidden"}) {
        jdbc.update("update knowledge set status = ? where key = ? and lang = 'vi'", status, key);
        bumpKnowledgeVersion();
        var response = reading("basic", "{\"lang\":\"vi\"}", "known", INTERNAL);
        assertThat(response.statusCode()).isEqualTo(200);
        var sun = JSON.readTree(response.body()).path("sections").get(1);
        assertThat(sun.path("status").asString()).isEqualTo("limited");
        assertThat(sun.path("text").asString()).isNotEqualTo(find(key));
      }
    } finally {
      jdbc.update("update knowledge set status = 'approved' where key = ? and lang = 'vi'", key);
      bumpKnowledgeVersion();
    }
  }

  /** What an import (here: by another pod) does after changing rows. */
  private void bumpKnowledgeVersion() {
    jdbc.update("update knowledge_meta set version = version + 1 where id = 1");
  }

  private String find(String key) {
    return jdbc.queryForObject(
        "select content from knowledge where key = ? and lang = 'vi'", String.class, key);
  }

  @Test
  void qa_streams_grounded_answers_and_replays_a_paid_id_once() throws Exception {
    UUID id = UUID.randomUUID();
    String question = "Mặt Trời trong bản đồ sao của tôi nói gì?";
    String payload = qaPayload(id, "PAID", "TinhCach", question);
    var first = qa("POST", "/astro/qa/readings", payload, "paid");
    assertThat(first.statusCode()).isEqualTo(200);
    assertThat(first.headers().firstValue("content-type").orElse(""))
        .startsWith("text/event-stream");
    assertThat(first.body())
        .contains("event:meta", "event:delta", "event:done", "Bạch Dương", "\"source\":\"llm\"")
        .doesNotContain("private-fixture", "1990-04-02");
    var replay = qa("POST", "/astro/qa/readings", payload, "paid");
    assertThat(replay.body()).isEqualTo(first.body());
    assertThat(CONSUMES.get(id)).isEqualTo(1);

    String followUp =
        "{\"message_id\":\""
            + UUID.randomUUID()
            // a new point: "giải thích thêm" would only show the Sun passage again, which a
            // follow-up never repeats
            + "\",\"question\":\"Còn Mặt Trăng của tôi thì sao?\"}";
    assertThat(qa("POST", "/astro/qa/readings/" + id + "/follow-ups", followUp, "paid").body())
        .contains("event:done", "\"seq\":1");
    var detail = qa("GET", "/astro/qa/readings/" + id, "", "paid");
    assertThat(detail.statusCode()).isEqualTo(200);
    assertThat(JSON.readTree(detail.body()).path("messages").size()).isEqualTo(2);
    assertThat(qa("GET", "/astro/qa/readings/" + id, "", "known").statusCode()).isEqualTo(404);
    assertThat(
            jdbc.queryForObject(
                "select position(?::bytea in question_enc) from qa_message where reading_id = ? and seq = 0",
                Integer.class,
                question.getBytes(StandardCharsets.UTF_8),
                id))
        .isZero();
  }

  @Test
  void qa_refuses_outside_scope_and_enforces_site_profile_and_credits() throws Exception {
    UUID id = UUID.randomUUID();
    String paid = qaPayload(id, "PAID", "TinhCach", "Mặt Trời trong bản đồ sao nói gì?");
    problem(qa("POST", "/astro/qa/readings", paid, "tuvi"), 401);
    problem(qa("POST", "/astro/qa/readings", paid, "known"), 403);
    problem(
        qa(
            "POST",
            "/astro/qa/readings",
            qaPayload(id, "FREE", "TinhCach", "Mặt Trời trong bản đồ sao nói gì?"),
            "missing"),
        409);
    var noCredits =
        qa(
            "POST",
            "/astro/qa/readings",
            qaPayload(id, "PAID", "GiaDao", "Gia đạo trong bản đồ sao nói gì?"),
            "paid");
    problem(noCredits, 409);
    assertThat(JSON.readTree(noCredits.body()).path("reason").asString()).isEqualTo("no_credits");
    var refused =
        qa(
            "POST",
            "/astro/qa/readings",
            qaPayload(id, "PAID", "TinhCach", "Pluto trong bản đồ sao nói gì?"),
            "paid");
    assertThat(refused.body()).contains("event:refused", "\"reason\":\"insufficient\"");
    assertThat(CONSUMES).doesNotContainKey(id);
  }

  @Test
  void qa_refunds_once_when_the_model_has_no_approved_material() throws Exception {
    UUID id = UUID.randomUUID();
    String payload = qaPayload(id, "PAID", "TinhDuyen", "Sao Kim trong bản đồ sao nói gì?");
    var response = qa("POST", "/astro/qa/readings", payload, "paid");
    assertThat(response.body()).contains("event:refused", "\"reason\":\"insufficient\"");
    assertThat(qa("POST", "/astro/qa/readings", payload, "paid").body())
        .contains("event:refused", "\"reason\":\"insufficient\"");
    assertThat(CONSUMES.get(id)).isEqualTo(1);
    assertThat(REFUNDS.get(id)).isEqualTo(1);
  }

  private static String qaPayload(UUID id, String kind, String topic, String question) {
    return JSON.createObjectNode()
        .put("reading_id", id.toString())
        .put("kind", kind)
        .put("topic", topic)
        .put("question", question)
        .put("lang", "vi")
        .toString();
  }

  private HttpResponse<String> qa(String method, String path, String payload, String bearer)
      throws Exception {
    var request =
        request(path)
            .header("X-Internal-Token", INTERNAL)
            .header("Authorization", "Bearer " + bearer);
    if (!payload.isEmpty()) {
      request.header("Content-Type", "application/json");
    }
    return HTTP.send(
        request
            .method(
                method,
                payload.isEmpty()
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(payload))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static ArrayList<String> sectionIds(JsonNode response) {
    var result = new ArrayList<String>();
    response.path("sections").forEach(section -> result.add(section.path("id").asString()));
    return result;
  }

  private static void problem(HttpResponse<String> response, int status) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("content-type").orElse(""))
        .startsWith("application/problem+json");
    assertThat(JSON.readTree(response.body()).has("trace_id")).isTrue();
  }

  private HttpResponse<String> reading(
      String endpoint, String payload, String bearer, String internal) throws Exception {
    var request =
        request("/astro/readings/" + endpoint)
            .header("X-Internal-Token", internal)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(payload));
    if (bearer != null) {
      request.header("Authorization", "Bearer " + bearer);
    }
    return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(String path) throws Exception {
    return HTTP.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
        .timeout(Duration.ofSeconds(10));
  }

  private static HttpServer startUpstream() {
    try {
      HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      server.createContext("/me", ReadingIT::session);
      server.createContext("/me/astro-profile", ReadingIT::profile);
      server.createContext("/internal/credits/consume", ReadingIT::consume);
      server.createContext("/internal/credits/refund", ReadingIT::refund);
      server.createContext("/astro/chart", ReadingIT::chart);
      server.createContext("/astro/transits", ReadingIT::transits);
      server.start();
      return server;
    } catch (IOException e) {
      throw new IllegalStateException("Cannot start test upstream", e);
    }
  }

  private static String upstreamUrl() {
    return "http://127.0.0.1:" + UPSTREAM.getAddress().getPort();
  }

  private static void profile(HttpExchange exchange) throws IOException {
    var headers = exchange.getRequestHeaders();
    if (!"astro".equals(headers.getFirst("X-Site"))
        || !INTERNAL.equals(headers.getFirst("X-Internal-Token"))
        || !"GET".equals(exchange.getRequestMethod())) {
      respond(exchange, 500, "{}");
      return;
    }
    switch (headers.getFirst("Authorization")) {
      case "Bearer invalid" -> respond(exchange, 401, "{}");
      case "Bearer missing" -> respond(exchange, 404, "{}");
      case "Bearer malformed" -> respond(exchange, 200, "{private-fixture");
      case "Bearer offline" -> respond(exchange, 502, "private-fixture");
      case "Bearer slow" -> {
        try {
          Thread.sleep(3500);
          respond(exchange, 503, "private-fixture");
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          exchange.close();
        }
      }
      case "Bearer known", "Bearer unknown", "Bearer engine-invalid", "Bearer paid" ->
          respond(
              exchange,
              200,
              """
          {"id":"fixture","label":"private-fixture","birth":{"birth":"1990-04-02T12:30","zone":"Europe/Oslo",
          "lat":68.82,"lon":16.54,"placeLabel":"private-fixture","timeKnown":%s},"houseSystem":"%s","birthLocked":false}
          """
                  .formatted(
                      !"Bearer unknown".equals(headers.getFirst("Authorization")),
                      "Bearer engine-invalid".equals(headers.getFirst("Authorization"))
                          ? "equal"
                          : "placidus"));
      default -> respond(exchange, 500, "{}");
    }
  }

  private static void session(HttpExchange exchange) throws IOException {
    var authorization = exchange.getRequestHeaders().getFirst("Authorization");
    if (!scoped(exchange) || "Bearer tuvi".equals(authorization)) {
      respond(exchange, 401, "{}");
    } else if ("Bearer paid".equals(authorization)) {
      respond(
          exchange,
          200,
          "{\"kind\":\"account\",\"account_id\":\"65f61011-2eef-4cca-8bd2-2150f1be55a0\"}");
    } else {
      respond(
          exchange,
          200,
          "{\"kind\":\"guest\",\"guest_id\":\"c48fd9da-63ff-4c1f-901d-cc42eb2a380c\"}");
    }
  }

  private static void consume(HttpExchange exchange) throws IOException {
    if (!scoped(exchange)) {
      respond(exchange, 401, "{}");
      return;
    }
    var body = JSON.readTree(exchange.getRequestBody());
    if ("GiaDao".equals(body.path("topic").asString())) {
      respond(exchange, 409, "{\"reason\":\"no_credits\"}");
      return;
    }
    CONSUMES.merge(UUID.fromString(body.path("reading_id").asString()), 1, Integer::sum);
    respond(exchange, 200, "{\"source\":\"CREDIT\"}");
  }

  private static void refund(HttpExchange exchange) throws IOException {
    if (!scoped(exchange)) {
      respond(exchange, 401, "{}");
      return;
    }
    var body = JSON.readTree(exchange.getRequestBody());
    REFUNDS.merge(UUID.fromString(body.path("reading_id").asString()), 1, Integer::sum);
    respond(exchange, 200, "{\"refunded\":true}");
  }

  private static boolean scoped(HttpExchange exchange) {
    var headers = exchange.getRequestHeaders();
    return "astro".equals(headers.getFirst("X-Site"))
        && INTERNAL.equals(headers.getFirst("X-Internal-Token"));
  }

  private static void chart(HttpExchange exchange) throws IOException {
    var request = JSON.readTree(exchange.getRequestBody());
    if (!validEngineBirth(request) || !"POST".equals(exchange.getRequestMethod())) {
      respond(exchange, 500, "{}");
      return;
    }
    if ("equal".equals(request.path("houseSystem").asString())) {
      respond(exchange, 200, "{\"private-fixture\":true}");
      return;
    }
    boolean known = request.path("timeKnown").asBoolean();
    if (known) {
      respond(
          exchange,
          200,
          """
          {"timeKnown":true,"houseSystem":"placidus","houseFallback":"whole-sign","moonSignUncertain":false,
           "school":"tropical;houses=whole-sign;node=true;aspects=ptolemaic-v1",
           "bodies":[{"key":"Sun","sign":"Aries","house":1},{"key":"Moon","sign":"Gemini","house":3}],
           "angles":{"asc":{"sign":"Aries"},"mc":{"sign":"Capricorn"}},"aspects":[]}
          """);
    } else {
      respond(
          exchange,
          200,
          """
          {"timeKnown":false,"houseSystem":"placidus","moonSignUncertain":true,
           "school":"tropical;houses=placidus;node=true;aspects=ptolemaic-v1",
           "bodies":[{"key":"Sun","sign":"Aries"},{"key":"Moon","sign":"Gemini"}],"aspects":[]}
          """);
    }
  }

  private static void transits(HttpExchange exchange) throws IOException {
    var request = JSON.readTree(exchange.getRequestBody());
    if (!validEngineBirth(request.path("natal"))
        || !"2026-12-03".equals(request.path("date").asString())
        || !"Asia/Ho_Chi_Minh".equals(request.path("viewerZone").asString())
        || request.path("natal").path("timeKnown").asBoolean()) {
      respond(exchange, 500, "{}");
      return;
    }
    respond(
        exchange,
        200,
        """
        {"date":"2026-12-03","moon":{"sign":"Gemini","deg":12.5,"house":4,"houseBasis":"solar","phase":"full"},
         "moonIngress":{"at":"16:25","sign":"Cancer"},"aspects":[{"a":"Venus","b":"Moon","type":"trine"}]}
        """);
  }

  private static boolean validEngineBirth(JsonNode birth) {
    return birth.size() == 6
        && "1990-04-02T12:30".equals(birth.path("birth").asString())
        && "Europe/Oslo".equals(birth.path("zone").asString())
        && birth.path("lat").asDouble() == 68.82
        && birth.path("lon").asDouble() == 16.54
        && birth.path("timeKnown").isBoolean();
  }

  private static void respond(HttpExchange exchange, int status, String body) throws IOException {
    try (exchange) {
      byte[] data = body.getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(status, data.length);
      exchange.getResponseBody().write(data);
    }
  }
}
