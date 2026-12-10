package dev.platform.identity;

import static dev.platform.identity.support.HttpIdentity.PROFILE_BODY;
import static dev.platform.identity.support.HttpIdentity.json;
import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.identity.application.MailerPort;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.identity.support.HttpIdentity;
import dev.platform.identity.support.HttpIdentity.Login;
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
 * Admin accounts end to end on Postgres: only the configured username or verified email on the tử
 * vi site asks without being charged; nothing else becomes an admin.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
@Import(AdminIT.RecordingMailer.class)
class AdminIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final List<URI> VERIFY = new CopyOnWriteArrayList<>();
  static final String PW = "ngựa-ô-chạy-xa-lắm";
  static final String ADMIN_NAME = "local-test-admin";
  static final String ADMIN_EMAIL = "admin@example.test";

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void props(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("identity.admin.usernames", () -> " LOCAL-TEST-ADMIN ");
    registry.add("identity.admin.emails", () -> ADMIN_EMAIL);
    registry.add("identity.admin.daily-cap", () -> "3");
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
        public void sendPasswordReset(Site site, Email to, URI link, String lang) {}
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

  private Login signup(String username, String email, String bearer, String site) throws Exception {
    String mail = email == null ? "" : ",\"email\":\"" + email + "\"";
    HttpResponse<String> created =
        api.send(
            "POST",
            "/auth/password/signup",
            bearer,
            "{\"username\":\"" + username + "\",\"password\":\"" + PW + "\"" + mail + "}",
            site);
    assertThat(created.statusCode()).isEqualTo(201);
    return new Login(
        UUID.fromString(json(created).get("account_id").asString()),
        json(created).get("session_token").asString());
  }

  private JsonView entitlements(Login login, String site) throws Exception {
    HttpResponse<String> response = api.send("GET", "/me/entitlements", login.token(), null, site);
    assertThat(response.statusCode()).isEqualTo(200);
    return new JsonView(
        json(response).get("admin").asBoolean(), json(response).get("credits").asInt());
  }

  record JsonView(boolean admin, int credits) {}

  private void withProfile(Login login) throws Exception {
    assertThat(api.send("PUT", "/me/profile", login.token(), PROFILE_BODY).statusCode())
        .isEqualTo(200);
  }

  private long ledgerRows(UUID accountId) {
    return jdbc.queryForObject(
        "select count(*) from credit_ledger where account_id = ?::uuid",
        Long.class,
        accountId.toString());
  }

  @Test
  void the_listed_username_asks_free_up_to_the_cap_and_lookalikes_are_not_admins(
      CapturedOutput output) throws Exception {
    // a guest that signs up under another name is merged into a normal account
    Login other = signup("not-the-admin", null, api.guestToken(), null);
    Login admin = signup(ADMIN_NAME, null, null, null);
    Login astro = signup(ADMIN_NAME, null, null, "astro");

    assertThat(entitlements(admin, null)).isEqualTo(new JsonView(true, 1));
    assertThat(entitlements(other, null).admin()).isFalse();
    assertThat(entitlements(astro, "astro").admin()).isFalse();
    String guest = api.guestToken();
    assertThat(api.send("GET", "/me/entitlements", guest, null).statusCode()).isEqualTo(403);

    withProfile(admin);
    long rows = ledgerRows(admin.accountId());
    for (int i = 0; i < 3; i++) {
      HttpResponse<String> consumed = api.consume(admin.accountId(), UUID.randomUUID(), "TaiLoc");
      assertThat(consumed.statusCode()).isEqualTo(200);
      assertThat(json(consumed).get("source").asString()).isEqualTo("ADMIN");
      assertThat(json(consumed).get("credits_left").asInt()).isEqualTo(1);
    }
    HttpResponse<String> capped = api.consume(admin.accountId(), UUID.randomUUID(), "TaiLoc");
    assertThat(capped.statusCode()).isEqualTo(409);
    assertThat(json(capped).get("reason").asString()).isEqualTo("daily_cap");
    assertThat(entitlements(admin, null)).isEqualTo(new JsonView(true, 1));
    assertThat(ledgerRows(admin.accountId())).isEqualTo(rows);

    withProfile(other);
    HttpResponse<String> charged = api.consume(other.accountId(), UUID.randomUUID(), "TaiLoc");
    assertThat(json(charged).get("source").asString()).isEqualTo("CREDIT");
    assertThat(entitlements(other, null).credits()).isZero();
    assertThat(output.getAll()).doesNotContainIgnoringCase(ADMIN_NAME);
  }

  @Test
  void only_a_verified_tuvi_email_makes_an_admin(CapturedOutput output) throws Exception {
    // a password sign-up that typed the admin address: pending until its link is used
    Login pending = signup("pending-mail", ADMIN_EMAIL, null, null);
    assertThat(entitlements(pending, null).admin()).isFalse();
    withProfile(pending);
    assertThat(
            json(api.consume(pending.accountId(), UUID.randomUUID(), "SuNghiep"))
                .get("source")
                .asString())
        .isEqualTo("CREDIT");

    Login verified = api.login(ADMIN_EMAIL); // magic link: the address is verified
    assertThat(entitlements(verified, null)).isEqualTo(new JsonView(true, 1));
    withProfile(verified);
    UUID reading = UUID.randomUUID();
    assertThat(
            json(api.consume(verified.accountId(), reading, "SuNghiep")).get("source").asString())
        .isEqualTo("ADMIN");
    String refund = "{\"reading_id\":\"" + reading + "\"}";
    assertThat(api.send("POST", "/internal/credits/refund", null, refund).statusCode())
        .isEqualTo(200);
    assertThat(api.consume(verified.accountId(), reading, "SuNghiep").statusCode()).isEqualTo(409);
    assertThat(entitlements(verified, null).credits()).isEqualTo(1);

    // the same address on the astrology site is a separate, normal account
    api.send("POST", "/auth/magic-links", null, "{\"email\":\"" + ADMIN_EMAIL + "\"}", "astro");
    String query = HttpIdentity.LINKS.get(HttpIdentity.LINKS.size() - 1).getRawQuery();
    String token = query.substring(query.indexOf("token=") + "token=".length());
    HttpResponse<String> astroLogin =
        api.send(
            "POST", "/auth/magic-links/verify", null, "{\"token\":\"" + token + "\"}", "astro");
    assertThat(astroLogin.statusCode()).isEqualTo(200);
    Login astro =
        new Login(
            UUID.fromString(json(astroLogin).get("account_id").asString()),
            json(astroLogin).get("session_token").asString());
    assertThat(astro.accountId()).isNotEqualTo(verified.accountId());
    assertThat(entitlements(astro, "astro").admin()).isFalse();
    assertThat(output.getAll()).doesNotContain(ADMIN_EMAIL);
  }
}
