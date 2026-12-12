package dev.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The V8 site columns and per-site uniqueness against real Postgres, migrated by Flyway. */
class SiteSchemaIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final String UNIQUE_VIOLATION = "23505";
  static final String CHECK_VIOLATION = "23514";

  static JdbcTemplate jdbc;

  @BeforeAll
  static void migrate() {
    POSTGRES.start();
    var dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(dataSource).load().migrate();
    jdbc = new JdbcTemplate(dataSource);
  }

  private static UUID account(String site, String email) {
    UUID id = UUID.randomUUID();
    jdbc.update("insert into account (id, site, email) values (?, ?, ?)", id, site, email);
    return id;
  }

  private static String sqlState(Throwable thrown) {
    for (Throwable t = thrown; t != null; t = t.getCause()) {
      if (t instanceof SQLException sql) {
        return sql.getSQLState();
      }
    }
    return null;
  }

  @Test
  void the_same_email_has_one_account_per_site() {
    account("tuvi", "a@x.vn");
    account("astro", "a@x.vn");

    assertThatThrownBy(() -> account("tuvi", "a@x.vn"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(UNIQUE_VIOLATION));
  }

  @Test
  void a_username_is_unique_per_site_ignoring_case() {
    UUID tuvi = account("tuvi", null);
    UUID astro = account("astro", null);
    UUID astroOther = account("astro", null);
    String insert =
        "insert into account_credential (account_id, site, username, password_hash)"
            + " values (?, ?, ?, 'hash')";

    jdbc.update(insert, tuvi, "tuvi", "tuan");
    jdbc.update(insert, astro, "astro", "Tuan");

    assertThatThrownBy(() -> jdbc.update(insert, astroOther, "astro", "TUAN"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(UNIQUE_VIOLATION));
  }

  @Test
  void the_same_provider_subject_has_one_identity_per_site() {
    UUID tuvi = account("tuvi", null);
    UUID astro = account("astro", null);
    String insert =
        "insert into account_identity (site, provider, subject, account_id) values (?, ?, ?, ?)";

    jdbc.update(insert, "tuvi", "google", "s1", tuvi);
    jdbc.update(insert, "astro", "google", "s1", astro);

    assertThat(
            jdbc.queryForObject(
                "select count(*) from account_identity where provider = 'google' and subject = 's1'",
                Long.class))
        .isEqualTo(2L);
  }

  @Test
  void find_accounts_and_usernames_are_separate_from_tuvi() {
    UUID tuvi = account("tuvi", "same@x.vn");
    UUID find = account("find", "same@x.vn");
    UUID findOther = account("find", null);
    String insert =
        "insert into account_credential (account_id, site, username, password_hash)"
            + " values (?, ?, ?, 'hash')";

    jdbc.update(insert, tuvi, "tuvi", "shared-name");
    jdbc.update(insert, find, "find", "shared-name");

    assertThat(tuvi).isNotEqualTo(find);
    assertThatThrownBy(() -> account("find", "same@x.vn"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(UNIQUE_VIOLATION));
    assertThatThrownBy(() -> jdbc.update(insert, findOther, "find", "SHARED-NAME"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(UNIQUE_VIOLATION));
    for (String table :
        new String[] {
          "guest",
          "session",
          "magic_link",
          "oidc_login",
          "account_identity",
          "page_view_day",
          "visitor_day"
        }) {
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from pg_constraint where conrelid = ?::regclass"
                      + " and contype = 'c' and pg_get_constraintdef(oid) like '%find%'",
                  Long.class, table))
          .as(table)
          .isEqualTo(1L);
    }
  }

  @Test
  void an_unknown_site_is_a_check_violation() {
    assertThatThrownBy(() -> account("moon", "moon@x.vn"))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
    assertThatThrownBy(
            () -> jdbc.update("insert into guest (id, site) values (?, 'moon')", UUID.randomUUID()))
        .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
  }

  @Test
  void a_row_inserted_without_a_site_is_tuvi() {
    UUID guest = UUID.randomUUID();
    jdbc.update("insert into guest (id) values (?)", guest);
    UUID acct = UUID.randomUUID();
    jdbc.update("insert into account (id, email) values (?, 'default@x.vn')", acct);

    assertThat(jdbc.queryForObject("select site from guest where id = ?", String.class, guest))
        .isEqualTo("tuvi");
    assertThat(jdbc.queryForObject("select site from account where id = ?", String.class, acct))
        .isEqualTo("tuvi");
  }

  @Test
  void every_site_aware_table_has_a_site_column_and_google_sub_is_gone() {
    assertThat(
            jdbc.queryForList(
                "select table_name from information_schema.columns"
                    + " where table_schema = 'public' and column_name = 'site'",
                String.class))
        .containsExactlyInAnyOrder(
            "account",
            "guest",
            "session",
            "magic_link",
            "oidc_login",
            "account_credential",
            "account_identity",
            "page_view_day",
            "visitor_day");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from information_schema.columns where table_schema = 'public'"
                    + " and table_name = 'account' and column_name = 'google_sub'",
                Long.class))
        .isZero();
  }
}
