package dev.platform.identity;

import static dev.platform.identity.support.HttpIdentity.json;
import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.identity.application.RelativeCommand;
import dev.platform.identity.application.RelativeUseCase;
import dev.platform.identity.domain.BirthData;
import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.Relation;
import dev.platform.identity.support.HttpIdentity;
import dev.platform.identity.support.HttpIdentity.Login;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/** /me/relatives against real Postgres: CRUD, the 2-relative limit under concurrency, isolation. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(RelativeApiIT.RecordingMailer.class)
class RelativeApiIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void props(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @TestConfiguration
  static class RecordingMailer {
    @Bean
    @Primary
    dev.platform.identity.application.MailerPort recordingMailer() {
      return (site, to, link, lang) -> HttpIdentity.LINKS.add(link);
    }
  }

  static final String SON =
      "{\"relation\":\"con_trai\",\"label\":\"Minh\",\"birth\":{\"birth\":\"2015-06-01T08:00\","
          + "\"gender\":\"male\"},\"calendar\":\"VN\"}";
  static final String MOTHER =
      "{\"relation\":\"me\",\"label\":\"Mẹ\",\"birth\":{\"birth\":\"1965-02-10T23:30\","
          + "\"zone\":\"Asia/Ho_Chi_Minh\",\"gender\":\"female\"},\"calendar\":\"CN\"}";

  @LocalServerPort int port;
  @Autowired JdbcTemplate jdbc;
  @Autowired RelativeUseCase relatives;
  HttpIdentity api;

  @BeforeEach
  void client() {
    api = new HttpIdentity(port);
  }

  private Login account() throws Exception {
    return api.login("relatives-" + UUID.randomUUID() + "@example.org");
  }

  private int rows(UUID accountId) {
    return jdbc.queryForObject(
        "select count(*) from relative_profile where account_id = ?", Integer.class, accountId);
  }

  @Test
  void crud_round_trip_over_http() throws Exception {
    Login login = account();

    HttpResponse<String> created = api.send("POST", "/me/relatives", login.token(), SON);
    assertThat(created.statusCode()).isEqualTo(201);
    JsonNode son = json(created);
    String id = son.get("id").asString();
    assertThat(son.get("relation").asString()).isEqualTo("con_trai");
    assertThat(son.get("birth").get("zone").asString()).isEqualTo("Asia/Ho_Chi_Minh");
    assertThat(son.get("locked").asBoolean()).isFalse();
    byte[] sealed =
        jdbc.queryForObject(
            "select birth_enc from relative_profile where id = ?::uuid", byte[].class, id);
    assertThat(new String(sealed, StandardCharsets.ISO_8859_1)).doesNotContain("2015-06-01");

    JsonNode list = json(api.send("GET", "/me/relatives", login.token(), null));
    assertThat(list).hasSize(1);
    assertThat(list.get(0).get("label").asString()).isEqualTo("Minh");

    HttpResponse<String> updated =
        api.send("PUT", "/me/relatives/" + id, login.token(), SON.replace("Minh", "Bé Minh"));
    assertThat(updated.statusCode()).isEqualTo(200);
    assertThat(json(updated).get("label").asString()).isEqualTo("Bé Minh");
    assertThat(
            json(api.send("GET", "/me/relatives/" + id, login.token(), null))
                .get("label")
                .asString())
        .isEqualTo("Bé Minh");

    assertThat(api.send("DELETE", "/me/relatives/" + id, login.token(), null).statusCode())
        .isEqualTo(204);
    assertThat(json(api.send("GET", "/me/relatives", login.token(), null))).isEmpty();
  }

  @Test
  void a_relation_that_contradicts_the_gender_is_400() throws Exception {
    Login login = account();

    HttpResponse<String> response =
        api.send("POST", "/me/relatives", login.token(), MOTHER.replace("female", "male"));

    assertThat(response.statusCode()).isEqualTo(400);
    JsonNode error = json(response).get("errors").get(0);
    assertThat(error.get("field").asString()).isEqualTo("relation");
    assertThat(error.get("message").asString()).isEqualTo("relation_gender_mismatch");
    assertThat(response.body()).doesNotContain("1965");
  }

  @Test
  void a_locked_relative_keeps_its_birth_and_relation_and_cannot_be_deleted() throws Exception {
    Login login = account();
    String id = json(api.send("POST", "/me/relatives", login.token(), SON)).get("id").asString();
    relatives.lockBirth(login.accountId(), UUID.fromString(id), java.time.Instant.now());

    HttpResponse<String> birth =
        api.send("PUT", "/me/relatives/" + id, login.token(), SON.replace("2015", "2016"));
    HttpResponse<String> relation =
        api.send("PUT", "/me/relatives/" + id, login.token(), SON.replace("con_trai", "em_trai"));
    HttpResponse<String> delete = api.send("DELETE", "/me/relatives/" + id, login.token(), null);
    HttpResponse<String> label =
        api.send("PUT", "/me/relatives/" + id, login.token(), SON.replace("Minh", "Bin"));

    assertThat(birth.statusCode()).isEqualTo(409);
    assertThat(json(birth).get("reason").asString()).isEqualTo("profile_locked");
    assertThat(relation.statusCode()).isEqualTo(409);
    assertThat(json(relation).get("reason").asString()).isEqualTo("relative_locked");
    assertThat(delete.statusCode()).isEqualTo(409);
    assertThat(json(delete).get("reason").asString()).isEqualTo("relative_locked");
    assertThat(label.statusCode()).isEqualTo(200);
    assertThat(json(label).get("locked").asBoolean()).isTrue();
    assertThat(rows(login.accountId())).isEqualTo(1);
  }

  @Test
  void a_third_relative_is_409_relatives_full() throws Exception {
    Login login = account();
    assertThat(api.send("POST", "/me/relatives", login.token(), SON).statusCode()).isEqualTo(201);
    assertThat(api.send("POST", "/me/relatives", login.token(), MOTHER).statusCode())
        .isEqualTo(201);

    HttpResponse<String> third = api.send("POST", "/me/relatives", login.token(), SON);

    assertThat(third.statusCode()).isEqualTo(409);
    assertThat(json(third).get("reason").asString()).isEqualTo("relatives_full");
    assertThat(rows(login.accountId())).isEqualTo(2);
  }

  @Test
  void concurrentCreate() throws Exception {
    Login login = account();
    assertThat(api.send("POST", "/me/relatives", login.token(), SON).statusCode()).isEqualTo(201);

    CountDownLatch start = new CountDownLatch(1);
    List<CompletableFuture<HttpResponse<String>>> posts =
        List.of(post(login, start), post(login, start));
    start.countDown();
    List<HttpResponse<String>> responses =
        posts.stream().map(f -> f.orTimeout(60, TimeUnit.SECONDS).join()).toList();

    assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409);
    HttpResponse<String> refused =
        responses.stream().filter(r -> r.statusCode() == 409).findFirst().orElseThrow();
    assertThat(json(refused).get("reason").asString()).isEqualTo("relatives_full");
    assertThat(rows(login.accountId())).isEqualTo(2);
  }

  private CompletableFuture<HttpResponse<String>> post(Login login, CountDownLatch start) {
    return CompletableFuture.supplyAsync(
        () -> {
          try {
            start.await();
            return new HttpIdentity(port).send("POST", "/me/relatives", login.token(), MOTHER);
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        });
  }

  @Test
  void otherAccountsRelative_404() throws Exception {
    Login owner = account();
    Login other = account();
    String id = json(api.send("POST", "/me/relatives", owner.token(), SON)).get("id").asString();

    for (HttpResponse<String> response :
        List.of(
            api.send("GET", "/me/relatives/" + id, other.token(), null),
            api.send("PUT", "/me/relatives/" + id, other.token(), SON),
            api.send("DELETE", "/me/relatives/" + id, other.token(), null))) {
      assertThat(response.statusCode()).isEqualTo(404);
      assertThat(json(response).get("reason").asString()).isEqualTo("not_found");
      assertThat(response.body()).doesNotContain("2015");
    }
    assertThat(json(api.send("GET", "/me/relatives", other.token(), null))).isEmpty();
    assertThat(rows(owner.accountId())).isEqualTo(1);
  }

  @Test
  void astroSite_404() throws Exception {
    String guest =
        json(api.send("POST", "/guests", null, null, "astro")).get("session_token").asString();
    api.send(
        "POST",
        "/auth/magic-links",
        guest,
        "{\"email\":\"relatives-astro-" + UUID.randomUUID() + "@example.org\"}",
        "astro");
    String query = HttpIdentity.LINKS.getLast().getRawQuery();
    String token = query.substring(query.indexOf("token=") + "token=".length());
    String astro =
        json(api.send(
                "POST",
                "/auth/magic-links/verify",
                guest,
                "{\"token\":\"" + token + "\"}",
                "astro"))
            .get("session_token")
            .asString();

    HttpResponse<String> list = api.send("GET", "/me/relatives", astro, null, "astro");
    HttpResponse<String> create = api.send("POST", "/me/relatives", astro, SON, "astro");

    assertThat(list.statusCode()).isEqualTo(404);
    assertThat(json(list).get("reason").asString()).isEqualTo("not_found");
    assertThat(create.statusCode()).isEqualTo(404);
  }

  @Test
  void guest_404() throws Exception {
    String guest = api.guestToken();

    HttpResponse<String> list = api.send("GET", "/me/relatives", guest, null);
    HttpResponse<String> create = api.send("POST", "/me/relatives", guest, SON);

    assertThat(list.statusCode()).isEqualTo(404);
    assertThat(json(list).get("reason").asString()).isEqualTo("not_found");
    assertThat(create.statusCode()).isEqualTo(404);
    assertThat(api.send("GET", "/me/relatives", null, null).statusCode()).isEqualTo(401);
  }

  @Test
  void deleteAccount_cascades() {
    UUID accountId = UUID.randomUUID();
    jdbc.update(
        "insert into account (id, email) values (?, ?)",
        accountId,
        "cascade-" + accountId + "@example.org");
    relatives.create(
        accountId,
        new RelativeCommand(
            Relation.CON_GAI,
            "Lan",
            new BirthData("2018-01-01T10:00", null, "female"),
            Calendar.VN));
    assertThat(rows(accountId)).isEqualTo(1);

    jdbc.update("delete from account where id = ?", accountId);

    assertThat(rows(accountId)).isZero();
  }
}
