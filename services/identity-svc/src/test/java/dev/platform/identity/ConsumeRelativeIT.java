package dev.platform.identity;

import static dev.platform.identity.support.HttpIdentity.json;
import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.identity.support.HttpIdentity;
import dev.platform.identity.support.HttpIdentity.Login;
import java.net.http.HttpResponse;
import java.util.UUID;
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

/** {@code POST /internal/credits/consume} with a {@code relative_id}, against real Postgres. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(ConsumeRelativeIT.RecordingMailer.class)
class ConsumeRelativeIT {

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

  static final String MOTHER =
      "{\"relation\":\"me\",\"label\":\"Mẹ\",\"birth\":{\"birth\":\"1965-02-10T23:30\","
          + "\"gender\":\"female\"},\"calendar\":\"VN\"}";

  @LocalServerPort int port;
  @Autowired JdbcTemplate jdbc;
  HttpIdentity api;

  @BeforeEach
  void client() {
    api = new HttpIdentity(port);
  }

  /** A fresh account (1 signup credit, no chart profile of its own) with one relative. */
  private Login account() throws Exception {
    return api.login("consume-relative-" + UUID.randomUUID() + "@example.org");
  }

  private UUID relative(Login login) throws Exception {
    HttpResponse<String> created = api.send("POST", "/me/relatives", login.token(), MOTHER);
    assertThat(created.statusCode()).isEqualTo(201);
    return UUID.fromString(json(created).get("id").asString());
  }

  private void familyMonth(UUID accountId) {
    jdbc.update(
        "insert into pass (id, account_id, kind, order_id, starts_at, ends_at, questions_included)"
            + " values (gen_random_uuid(), ?, 'FAMILY_MONTH', gen_random_uuid(),"
            + " now() - interval '1 hour', now() + interval '29 days', 6)",
        accountId);
  }

  private int ledgerSum(UUID accountId) {
    return jdbc.queryForObject(
        "select coalesce(sum(delta), 0) from credit_ledger where account_id = ?",
        Integer.class,
        accountId);
  }

  private boolean relativeLocked(UUID id) {
    return jdbc.queryForObject(
        "select birth_locked_at is not null from relative_profile where id = ?", Boolean.class, id);
  }

  private boolean accountLocked(UUID accountId) {
    return jdbc.queryForObject(
        "select birth_locked_at is not null from account where id = ?", Boolean.class, accountId);
  }

  @Test
  void relativeWithCreditsOnly_familyRequired_sameStatusAsNoCredits() throws Exception {
    Login login = account();
    UUID mother = relative(login);
    int before = ledgerSum(login.accountId());

    HttpResponse<String> refused =
        api.consume(login.accountId(), UUID.randomUUID(), "SucKhoe", mother);

    assertThat(refused.statusCode()).isEqualTo(409);
    assertThat(refused.headers().firstValue("content-type"))
        .hasValueSatisfying(type -> assertThat(type).startsWith("application/problem+json"));
    JsonNode problem = json(refused);
    assertThat(problem.get("reason").asString()).isEqualTo("family_pass_required");
    assertThat(problem.get("trace_id")).isNotNull();
    assertThat(refused.body()).doesNotContain("1965");
    assertThat(ledgerSum(login.accountId())).isEqualTo(before);
    assertThat(relativeLocked(mother)).isFalse();
  }

  @Test
  void relativeWithFamilyMonth_consumes_and_locks_only_the_relative() throws Exception {
    Login login = account();
    familyMonth(login.accountId());
    UUID mother = relative(login);
    UUID reading = UUID.randomUUID();

    HttpResponse<String> first = api.consume(login.accountId(), reading, "SucKhoe", mother);
    HttpResponse<String> again = api.consume(login.accountId(), reading, "SucKhoe", mother);

    assertThat(first.statusCode()).isEqualTo(200);
    assertThat(json(first).get("source").asString()).isEqualTo("PASS");
    assertThat(json(first).get("credits_left").asInt()).isEqualTo(1);
    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(again.body()).isEqualTo(first.body());
    JsonNode view = json(api.send("GET", "/me/entitlements", login.token(), null));
    assertThat(view.get("pass").get("questions_left").asInt()).isEqualTo(5);
    assertThat(view.get("features").toString()).contains("family");
    assertThat(relativeLocked(mother)).isTrue();
    assertThat(accountLocked(login.accountId())).isFalse();

    HttpResponse<String> delete =
        api.send("DELETE", "/me/relatives/" + mother, login.token(), null);
    assertThat(delete.statusCode()).isEqualTo(409);
    assertThat(json(delete).get("reason").asString()).isEqualTo("relative_locked");
  }

  @Test
  void relativeOfOtherAccount_404() throws Exception {
    Login owner = account();
    Login other = account();
    familyMonth(other.accountId());
    UUID mother = relative(owner);

    HttpResponse<String> response =
        api.consume(other.accountId(), UUID.randomUUID(), "SucKhoe", mother);

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.body()).doesNotContain("1965");
    assertThat(relativeLocked(mother)).isFalse();
    assertThat(
            json(api.send("GET", "/me/entitlements", other.token(), null))
                .get("pass")
                .get("questions_left")
                .asInt())
        .isEqualTo(6);
  }

  @Test
  void a_question_about_oneself_still_needs_the_own_chart_profile() throws Exception {
    Login login = account();
    familyMonth(login.accountId());

    HttpResponse<String> response = api.consume(login.accountId(), UUID.randomUUID(), "TaiLoc");

    assertThat(response.statusCode()).isEqualTo(409);
    assertThat(json(response).get("reason").asString()).isEqualTo("no_profile");
  }
}
