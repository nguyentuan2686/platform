package dev.platform.identity.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.identity.application.StoredSession;
import dev.platform.identity.domain.SessionToken;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Sessions are bound to a site: a token only resolves on the site it was issued for. */
class JdbcSessionRepositoryIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
  static final SecureRandom RANDOM = new SecureRandom();

  static JdbcTemplate jdbc;
  static JdbcSessionRepository repository;

  @BeforeAll
  static void migrate() {
    POSTGRES.start();
    var dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(dataSource).load().migrate();
    jdbc = new JdbcTemplate(dataSource);
    repository = new JdbcSessionRepository(JdbcClient.create(dataSource));
  }

  private static SessionToken guestSession(Site site) {
    UUID guest = UUID.randomUUID();
    repository.createGuest(guest, site, NOW);
    SessionToken token = SessionToken.generate(RANDOM);
    repository.save(
        new StoredSession(
            UUID.randomUUID(),
            token.sha256(),
            new Subject.Guest(guest),
            site,
            NOW,
            NOW.plus(Duration.ofDays(1))));
    return token;
  }

  @Test
  void a_tuvi_session_is_not_found_on_astro() {
    SessionToken token = guestSession(Site.TUVI);

    assertThat(repository.findActive(token.sha256(), Site.ASTRO, NOW)).isEmpty();
    assertThat(repository.findActive(token.sha256(), Site.TUVI, NOW)).isPresent();
  }

  @Test
  void an_astro_session_is_found_only_on_astro_and_stores_its_site() {
    SessionToken token = guestSession(Site.ASTRO);

    assertThat(repository.findActive(token.sha256(), Site.TUVI, NOW)).isEmpty();
    Subject subject = repository.findActive(token.sha256(), Site.ASTRO, NOW).orElseThrow();
    assertThat(subject).isInstanceOf(Subject.Guest.class);
    assertThat(
            jdbc.queryForObject(
                "select site from session where token_sha256 = ?", String.class, token.sha256()))
        .isEqualTo("astro");
    assertThat(
            jdbc.queryForObject("select site from guest where id = ?", String.class, subject.id()))
        .isEqualTo("astro");
  }
}
