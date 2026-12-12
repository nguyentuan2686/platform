package dev.platform.identity;

import static dev.platform.identity.support.HttpIdentity.json;
import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.identity.application.MailerPort;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.identity.support.HttpIdentity;
import java.net.URI;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Username/password end to end on Postgres: sign-up (guest merge, bonus, recovery code), login, the
 * throttle, the recovery code, password change, email verification and reset. Nothing secret may
 * reach the logs.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
@Import(PasswordLoginFlowIT.RecordingMailer.class)
class PasswordLoginFlowIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final List<URI> VERIFY = new CopyOnWriteArrayList<>();
  static final List<URI> RESET = new CopyOnWriteArrayList<>();
  static final String PW = "ngựa-ô-chạy-xa-lắm";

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
    MailerPort recordingMailer() {
      return new MailerPort() {
        @Override
        public void sendMagicLink(Site site, Email to, URI link, String lang) {
          HttpIdentity.LINKS.add(link);
        }

        @Override
        public void sendEmailVerification(Site site, Email to, URI link, String lang) {
          VERIFY.add(link);
        }

        @Override
        public void sendPasswordReset(Site site, Email to, URI link, String lang) {
          RESET.add(link);
        }
      };
    }
  }

  @LocalServerPort int port;
  @Autowired JdbcTemplate jdbc;
  HttpIdentity api;

  @BeforeEach
  void client() {
    api = new HttpIdentity(port);
  }

  private String unique() {
    return "u" + UUID.randomUUID().toString().substring(0, 8);
  }

  private HttpResponse<String> signup(String username, String email, String bearer)
      throws Exception {
    String mail = email == null ? "" : ",\"email\":\"" + email + "\"";
    return api.send(
        "POST",
        "/auth/password/signup",
        bearer,
        "{\"username\":\"" + username + "\",\"password\":\"" + PW + "\"" + mail + "}");
  }

  private HttpResponse<String> login(String username, String password) throws Exception {
    return api.send(
        "POST",
        "/auth/password/login",
        null,
        "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
  }

  private static String token(URI link) {
    return link.getRawQuery().replace("token=", "");
  }

  @Test
  void password_signup_and_login_are_isolated_by_site() throws Exception {
    String username = unique();
    String astroPassword = "khac-chac-chan-2026";
    var tuvi = signup(username, null, null);
    assertThat(tuvi.statusCode()).isEqualTo(201);
    String tuviId = json(tuvi).get("account_id").asString();

    String astroBody = "{\"username\":\"" + username + "\",\"password\":\"" + astroPassword + "\"}";
    var missing = api.send("POST", "/auth/password/login", null, astroBody, "astro");
    assertThat(missing.statusCode()).isEqualTo(401);
    var astro = api.send("POST", "/auth/password/signup", null, astroBody, "astro");
    assertThat(astro.statusCode()).isEqualTo(201);
    String astroId = json(astro).get("account_id").asString();
    assertThat(astroId).isNotEqualTo(tuviId);

    var login = api.send("POST", "/auth/password/login", null, astroBody, "astro");
    assertThat(login.statusCode()).isEqualTo(200);
    assertThat(json(login).get("account_id").asString()).isEqualTo(astroId);
    String astroToken = json(login).get("session_token").asString();
    assertThat(api.send("GET", "/me", astroToken, null).statusCode()).isEqualTo(401);
    var balance = api.send("GET", "/me/entitlements", astroToken, null, "astro");
    assertThat(balance.statusCode()).isEqualTo(200);
    assertThat(json(balance).get("credits").asInt()).isEqualTo(1);
    assertThat(
            api.credits(
                new HttpIdentity.Login(
                    UUID.fromString(tuviId), json(tuvi).get("session_token").asString())))
        .isEqualTo(1);
  }

  @Test
  void find_signup_is_a_separate_account_with_no_credits() throws Exception {
    String username = unique();
    String email = username + "@example.test";
    String body =
        "{\"username\":\""
            + username
            + "\",\"password\":\""
            + PW
            + "\",\"email\":\""
            + email
            + "\"}";
    var tuvi = api.send("POST", "/auth/password/signup", null, body);
    assertThat(tuvi.statusCode()).isEqualTo(201);

    var find = api.send("POST", "/auth/password/signup", null, body, "find");
    assertThat(find.statusCode()).isEqualTo(201);
    String findToken = json(find).get("session_token").asString();

    assertThat(json(find).get("account_id").asString())
        .isNotEqualTo(json(tuvi).get("account_id").asString());
    var me = api.send("GET", "/me", findToken, null, "find");
    assertThat(me.statusCode()).isEqualTo(200);
    assertThat(json(me).get("kind").asString()).isEqualTo("account");
    assertThat(api.send("GET", "/me", findToken, null).statusCode()).isEqualTo(401);
    var balance = api.send("GET", "/me/entitlements", findToken, null, "find");
    assertThat(balance.statusCode()).isEqualTo(200);
    assertThat(json(balance).get("credits").asInt()).isZero();
  }

  @Test
  void signup_login_change_and_recover(CapturedOutput output) throws Exception {
    String name = unique();
    String guest = api.guestToken();

    HttpResponse<String> created = signup(name.toUpperCase(), null, guest);

    assertThat(created.statusCode()).isEqualTo(201);
    String accountId = json(created).get("account_id").asString();
    String code = json(created).get("recovery_code").asString();
    String session = json(created).get("session_token").asString();
    assertThat(json(created).get("email_verification").asString()).isEqualTo("none");
    assertThat(code).matches("[0-9A-Z]{5}(-[0-9A-Z]{5}){3}");
    assertThat(api.credits(new HttpIdentity.Login(UUID.fromString(accountId), session)))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select password_hash from account_credential where account_id = ?::uuid",
                String.class,
                accountId))
        .startsWith("$argon2id$");
    assertThat(api.send("GET", "/me", guest, null).statusCode()).isEqualTo(401);
    assertThat(signup(name, null, null).statusCode()).isEqualTo(409);

    HttpResponse<String> ok = login(name, PW);
    assertThat(ok.statusCode()).isEqualTo(200);
    assertThat(json(ok).get("account_id").asString()).isEqualTo(accountId);
    HttpResponse<String> wrong = login(name, "sai-mat-khau-roi");
    HttpResponse<String> unknown = login(unique(), PW);
    assertThat(wrong.statusCode()).isEqualTo(401);
    assertThat(unknown.statusCode()).isEqualTo(401);
    assertThat(json(wrong).get("detail")).isEqualTo(json(unknown).get("detail"));

    HttpResponse<String> methods = api.send("GET", "/me/login-methods", session, null);
    assertThat(json(methods).get("username").asString()).isEqualTo(name);
    assertThat(json(methods).get("has_password").asBoolean()).isTrue();

    String other = json(ok).get("session_token").asString();
    String newPw = "mật-khẩu-mới-hơn-1";
    assertThat(
            api.send(
                    "POST",
                    "/me/password",
                    session,
                    "{\"current_password\":\"" + PW + "\",\"new_password\":\"" + newPw + "\"}")
                .statusCode())
        .isEqualTo(204);
    assertThat(api.send("GET", "/me", other, null).statusCode()).isEqualTo(401);
    assertThat(api.send("GET", "/me", session, null).statusCode()).isEqualTo(200);

    HttpResponse<String> recovered =
        api.send(
            "POST",
            "/auth/password/recover",
            null,
            "{\"username\":\""
                + name
                + "\",\"recovery_code\":\""
                + code.toLowerCase()
                + "\",\"new_password\":\"lại-mật-khẩu-khác-2\"}");
    assertThat(recovered.statusCode()).isEqualTo(200);
    assertThat(json(recovered).get("recovery_code").asString()).isNotEqualTo(code);
    assertThat(api.send("GET", "/me", session, null).statusCode()).isEqualTo(401);
    assertThat(login(name, "lại-mật-khẩu-khác-2").statusCode()).isEqualTo(200);

    String logs = output.getAll();
    assertThat(logs)
        .doesNotContain(PW)
        .doesNotContain(newPw)
        .doesNotContain(code)
        .doesNotContain(session)
        .doesNotContain(name);
  }

  @Test
  void the_throttle_answers_the_same_for_known_and_unknown_names() throws Exception {
    String name = unique();
    signup(name, null, null);
    String ghost = unique();
    for (int i = 0; i < 5; i++) {
      login(name, "sai-mat-khau-roi");
      login(ghost, "sai-mat-khau-roi");
    }

    HttpResponse<String> known = login(name, PW);
    HttpResponse<String> unknown = login(ghost, PW);

    assertThat(known.statusCode()).isEqualTo(429);
    assertThat(unknown.statusCode()).isEqualTo(429);
    assertThat(json(known).get("reason").asString()).isEqualTo("login_throttled");
    assertThat(known.headers().firstValue("Retry-After")).isPresent();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from auth_throttle where key like ?",
                Long.class,
                "%" + name + "%"))
        .isZero();
  }

  @Test
  void email_is_verified_by_link_and_then_resets_the_password() throws Exception {
    String name = unique();
    String email = name + "@example.org";
    HttpResponse<String> created = signup(name, email, null);
    assertThat(json(created).get("email_verification").asString()).isEqualTo("sent");
    String accountId = json(created).get("account_id").asString();
    assertThat(
            jdbc.queryForObject(
                "select email from account where id = ?::uuid", String.class, accountId))
        .isNull();

    URI verify = VERIFY.get(VERIFY.size() - 1);
    assertThat(
            api.send(
                    "POST",
                    "/auth/email-verifications/verify",
                    null,
                    "{\"token\":\"" + token(verify) + "\"}")
                .statusCode())
        .isEqualTo(204);
    assertThat(
            jdbc.queryForObject(
                "select email from account where id = ?::uuid", String.class, accountId))
        .isEqualTo(email);

    int before = RESET.size();
    assertThat(
            api.send("POST", "/auth/password/reset-requests", null, "{\"login\":\"" + email + "\"}")
                .statusCode())
        .isEqualTo(202);
    assertThat(
            api.send("POST", "/auth/password/reset-requests", null, "{\"login\":\"nobody-x\"}")
                .statusCode())
        .isEqualTo(202);
    assertThat(RESET).hasSize(before + 1);
    String resetToken = token(RESET.get(RESET.size() - 1));

    HttpResponse<String> reset =
        api.send(
            "POST",
            "/auth/password/resets",
            null,
            "{\"token\":\"" + resetToken + "\",\"new_password\":\"đặt-lại-mật-khẩu-3\"}");
    assertThat(reset.statusCode()).isEqualTo(200);
    assertThat(login(name, "đặt-lại-mật-khẩu-3").statusCode()).isEqualTo(200);
    assertThat(
            api.send(
                    "POST",
                    "/auth/password/resets",
                    null,
                    "{\"token\":\"" + resetToken + "\",\"new_password\":\"đặt-lại-mật-khẩu-4\"}")
                .statusCode())
        .isEqualTo(401);
  }
}
