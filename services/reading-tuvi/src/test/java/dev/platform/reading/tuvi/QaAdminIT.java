package dev.platform.reading.tuvi;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;

/** The owner's review API over a real paid question: tokens, content, review and audit log. */
@ExtendWith(OutputCaptureExtension.class)
class QaAdminIT extends QaItSupport {

  static final String ADMIN_TOKEN = "local-test-admin-token";
  static final String ADMIN_ID = "bbbbbbbb-0000-0000-0000-000000000001";
  static final String QUESTION = "Năm nay chuyện Tình Duyên của tôi thế nào";

  HttpResponse<String> admin(String method, String path, String body, String adminToken)
      throws Exception {
    HttpRequest.Builder b =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("X-Internal-Token", TOKEN)
            .header("X-Admin-Account", ADMIN_ID)
            .header("Accept", "application/json");
    if (adminToken != null) {
      b.header("X-Admin-Token", adminToken);
    }
    if (body != null) {
      b.header("Content-Type", "application/json")
          .method(method, HttpRequest.BodyPublishers.ofString(body));
    } else {
      b.method(method, HttpRequest.BodyPublishers.noBody());
    }
    return HttpClient.newHttpClient()
        .send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
  }

  JsonNode ok(HttpResponse<String> res) {
    assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
    return JSON.readTree(res.body());
  }

  UUID askPaid() throws Exception {
    UUID id = UUID.randomUUID();
    var res =
        send("POST", "/tuvi/qa/readings", ask(id, "PAID", "TinhDuyen", QUESTION), ACCOUNT_BEARER);
    assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
    assertThat(getJson("/tuvi/qa/readings/" + id, ACCOUNT_BEARER).get("status").asString())
        .isEqualTo("ANSWERED");
    return id;
  }

  @Test
  void the_admin_api_needs_the_admin_token_as_well_as_the_internal_one() throws Exception {
    assertThat(admin("GET", "/tuvi/admin/qa", null, null).statusCode()).isEqualTo(401);
    assertThat(admin("GET", "/tuvi/admin/qa/stats", null, "wrong").statusCode()).isEqualTo(401);
    var noInternal =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/tuvi/admin/qa"))
                    .header("X-Admin-Token", ADMIN_TOKEN)
                    .header("X-Admin-Account", ADMIN_ID)
                    .GET()
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(noInternal.statusCode()).isEqualTo(401);
    var problem = admin("GET", "/tuvi/admin/qa", null, null);
    assertThat(problem.headers().firstValue("content-type").orElse(""))
        .startsWith("application/problem+json");
    assertThat(problem.body()).contains("trace_id").doesNotContain(ADMIN_TOKEN);
  }

  @Test
  void list_search_thread_and_review_without_who_asked(CapturedOutput output) throws Exception {
    UUID id = askPaid();

    JsonNode list = ok(admin("GET", "/tuvi/admin/qa?q=tinh%20duyen", null, ADMIN_TOKEN));
    assertThat(list.get("search").get("limit").asInt()).isEqualTo(2000);
    assertThat(list.get("items")).hasSize(1);
    JsonNode item = list.get("items").get(0);
    assertThat(item.get("reading_id").asString()).isEqualTo(id.toString());
    assertThat(item.get("first_question").asString()).isEqualTo(QUESTION);
    assertThat(item.get("source").asString()).isEqualTo("llm");
    assertThat(item.get("kind").asString()).isEqualTo("paid");
    assertThat(item.get("rating").isNull()).isTrue();
    assertThat(ok(admin("GET", "/tuvi/admin/qa?q=khong%20co", null, ADMIN_TOKEN)).get("items"))
        .isEmpty();

    var threadRes = admin("GET", "/tuvi/admin/qa/" + id, null, ADMIN_TOKEN);
    JsonNode thread = ok(threadRes);
    assertThat(thread.get("prompt_version").asInt()).isPositive();
    assertThat(thread.get("turns").get(0).get("question").asString()).isEqualTo(QUESTION);
    assertThat(thread.get("turns").get(0).get("answer").asString()).isNotBlank();
    assertThat(threadRes.body())
        .doesNotContain(ACCOUNT.toString())
        .doesNotContain("1994")
        .doesNotContain("chart_hash")
        .doesNotContain("prompt\"");

    JsonNode review =
        ok(
            admin(
                "PUT",
                "/tuvi/admin/qa/" + id + "/review",
                "{\"rating\":\"bad\",\"note\":\"Thiếu thời điểm\"}",
                ADMIN_TOKEN));
    assertThat(review.get("rating").asString()).isEqualTo("bad");
    JsonNode after = ok(admin("GET", "/tuvi/admin/qa?kind=paid&source=llm", null, ADMIN_TOKEN));
    assertThat(after.get("items").get(0).get("rating").asString()).isEqualTo("bad");
    assertThat(after.get("search").isNull()).isTrue();
    assertThat(
            ok(admin("GET", "/tuvi/admin/qa/" + id, null, ADMIN_TOKEN))
                .get("review")
                .get("note")
                .asString())
        .isEqualTo("Thiếu thời điểm");

    JsonNode stats = ok(admin("GET", "/tuvi/admin/qa/stats", null, ADMIN_TOKEN));
    assertThat(stats.get("today").get("by_source").get("llm").asInt()).isGreaterThanOrEqualTo(1);

    assertThat(output.getOut())
        .contains("qa admin view reading_id=" + id + " admin=" + ADMIN_ID)
        .contains("qa admin review reading_id=" + id + " admin=" + ADMIN_ID + " rating=bad")
        .doesNotContain("Thiếu thời điểm");
  }

  @Test
  void bad_input_is_400_or_404() throws Exception {
    assertThat(admin("GET", "/tuvi/admin/qa?source=nope", null, ADMIN_TOKEN).statusCode())
        .isEqualTo(400);
    assertThat(admin("GET", "/tuvi/admin/qa?from=2026-13-01", null, ADMIN_TOKEN).statusCode())
        .isEqualTo(400);
    assertThat(admin("GET", "/tuvi/admin/qa/" + UUID.randomUUID(), null, ADMIN_TOKEN).statusCode())
        .isEqualTo(404);
    assertThat(admin("GET", "/tuvi/admin/qa/not-a-uuid", null, ADMIN_TOKEN).statusCode())
        .isEqualTo(404);
    assertThat(
            admin(
                    "PUT",
                    "/tuvi/admin/qa/" + UUID.randomUUID() + "/review",
                    "{\"rating\":\"meh\"}",
                    ADMIN_TOKEN)
                .statusCode())
        .isEqualTo(400);
  }
}
