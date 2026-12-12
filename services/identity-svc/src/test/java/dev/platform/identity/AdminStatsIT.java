package dev.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.starter.stats.VnDays;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The owner's stats API end to end on Postgres: both tokens required, zeros and 30-day series on an
 * empty site, page-view batches flushed by web show up in the traffic numbers.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminStatsIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final String INTERNAL = "local-test-internal-token";
  static final String ADMIN = "local-test-admin-token";

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void props(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("platform.internal-token", () -> INTERNAL);
    registry.add("identity.admin.api-token", () -> ADMIN);
  }

  @LocalServerPort int port;
  final HttpClient http = HttpClient.newHttpClient();

  private HttpResponse<String> call(
      String method, String path, String internal, String admin, String body) throws Exception {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json")
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (internal != null) {
      request.header("X-Internal-Token", internal);
    }
    if (admin != null) {
      request.header("X-Admin-Token", admin);
    }
    return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static JsonNode json(HttpResponse<String> response) {
    return JsonMapper.shared().readTree(response.body());
  }

  @Test
  void admin_endpoints_need_both_tokens() throws Exception {
    for (String path :
        new String[] {
          "/admin/stats",
          "/admin/accounts",
          "/admin/traffic",
          "/admin/accounts/x",
          "/%61dmin/stats",
          "/admin;x=y/stats"
        }) {
      assertThat(call("GET", path, INTERNAL, null, null).statusCode()).as(path).isEqualTo(401);
      assertThat(call("GET", path, INTERNAL, "wrong", null).statusCode()).as(path).isEqualTo(401);
      assertThat(call("GET", path, null, ADMIN, null).statusCode()).as(path).isEqualTo(401);
    }
    HttpResponse<String> denied = call("GET", "/admin/stats", INTERNAL, null, null);
    assertThat(denied.headers().firstValue("Content-Type"))
        .hasValueSatisfying(v -> assertThat(v).startsWith("application/problem+json"));
    assertThat(json(denied).has("trace_id")).isTrue();
  }

  @Test
  void stats_answer_windows_methods_and_30_point_series() throws Exception {
    HttpResponse<String> response = call("GET", "/admin/stats?site=astro", INTERNAL, ADMIN, null);

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode body = json(response);
    assertThat(body.get("accounts").get("prev_d30").isNumber()).isTrue();
    assertThat(body.get("accounts_by_method").has("email_only")).isTrue();
    assertThat(body.get("credits").get("granted").has("total")).isTrue();
    assertThat(body.get("series").get("sign_ins").size()).isEqualTo(30);
    assertThat(body.get("series").get("accounts").get(29).get("day").asString())
        .isEqualTo(VnDays.today(Clock.systemUTC()).toString());
    assertThat(call("GET", "/admin/stats?site=find", INTERNAL, ADMIN, null).statusCode())
        .isEqualTo(200);
    assertThat(call("GET", "/admin/stats?site=mars", INTERNAL, ADMIN, null).statusCode())
        .isEqualTo(400);
  }

  @Test
  void accounts_list_and_unknown_account_detail() throws Exception {
    HttpResponse<String> list =
        call("GET", "/admin/accounts?q=nobody&page=1", INTERNAL, ADMIN, null);
    assertThat(list.statusCode()).isEqualTo(200);
    assertThat(json(list).get("items").size()).isZero();
    assertThat(json(list).get("has_more").asBoolean()).isFalse();
    assertThat(
            call(
                    "GET",
                    "/admin/accounts/00000000-0000-0000-0000-000000000000",
                    INTERNAL,
                    ADMIN,
                    null)
                .statusCode())
        .isEqualTo(404);
    assertThat(call("GET", "/admin/accounts/not-an-id", INTERNAL, ADMIN, null).statusCode())
        .isEqualTo(404);
    assertThat(call("GET", "/admin/accounts?page=0", INTERNAL, ADMIN, null).statusCode())
        .isEqualTo(400);
  }

  @Test
  void a_flushed_batch_shows_up_in_traffic_and_a_bad_one_is_a_400_on_its_field() throws Exception {
    LocalDate today = VnDays.today(Clock.systemUTC());
    String batch =
        "{\"site\":\"tuvi\",\"views\":[{\"day\":\""
            + today
            + "\",\"path\":\"/vi/la-so\",\"referrer\":\"google\",\"device\":\"mobile\","
            + "\"count\":3}],\"visitors\":[{\"day\":\""
            + today
            + "\",\"hash\":\""
            + "c".repeat(64)
            + "\"}]}";

    assertThat(call("POST", "/internal/page-views", null, null, batch).statusCode()).isEqualTo(401);
    assertThat(call("POST", "/internal/page-views", INTERNAL, null, batch).statusCode())
        .isEqualTo(204);
    HttpResponse<String> traffic = call("GET", "/admin/traffic", INTERNAL, ADMIN, null);
    assertThat(traffic.statusCode()).isEqualTo(200);
    JsonNode body = json(traffic);
    assertThat(body.get("views").get("today").asLong()).isGreaterThanOrEqualTo(3);
    assertThat(body.get("visitors").has("total")).isFalse();
    assertThat(body.get("visitors").get("today").asLong()).isGreaterThanOrEqualTo(1);
    assertThat(body.get("top_pages_d30").get(0).has("path")).isTrue();
    assertThat(body.get("devices_d30").has("tablet")).isTrue();
    assertThat(body.get("series").get("visitors").size()).isEqualTo(30);
    // the find site counts its own page views (V12 widened the site checks)
    assertThat(
            call(
                    "POST",
                    "/internal/page-views",
                    INTERNAL,
                    null,
                    batch.replace("\"tuvi\"", "\"find\""))
                .statusCode())
        .isEqualTo(204);
    assertThat(call("GET", "/admin/traffic?site=find", INTERNAL, ADMIN, null).statusCode())
        .isEqualTo(200);

    HttpResponse<String> bad =
        call("POST", "/internal/page-views", INTERNAL, null, batch.replace("mobile", "phone"));
    assertThat(bad.statusCode()).isEqualTo(400);
    assertThat(bad.body()).contains("views.device").doesNotContain("phone");
  }
}
