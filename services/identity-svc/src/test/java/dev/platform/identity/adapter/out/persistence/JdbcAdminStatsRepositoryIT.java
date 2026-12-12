package dev.platform.identity.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.identity.application.AdminStatsPort.Metric;
import dev.platform.identity.application.AdminStatsUseCase.AccountSummary;
import dev.platform.identity.application.PageViewPort;
import dev.platform.identity.application.PageViewUseCase.PageViewRow;
import dev.platform.identity.application.PageViewUseCase.Ranked;
import dev.platform.identity.application.PageViewUseCase.VisitorRow;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.VnDays;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The admin aggregates and the page-view store against real Postgres and the migrations. */
class JdbcAdminStatsRepositoryIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);
  // 2026-12-10 23:59 VN and 2026-12-11 00:01 VN
  static final Instant LATE = Instant.parse("2026-12-10T16:59:00Z");
  static final Instant EARLY = Instant.parse("2026-12-10T17:01:00Z");
  static final Instant SINCE = VnDays.historyStart(TODAY);

  static JdbcTemplate jdbc;
  static JdbcAdminStatsRepository stats;
  static JdbcPageViewRepository pageViews;

  @BeforeAll
  static void migrate() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).load().migrate();
    jdbc = new JdbcTemplate(ds);
    stats = new JdbcAdminStatsRepository(JdbcClient.create(ds));
    pageViews = new JdbcPageViewRepository(jdbc);
  }

  @BeforeEach
  void clean() {
    jdbc.update("delete from profile_share");
    jdbc.update("delete from chart_profile");
    jdbc.update("delete from admin_use");
    jdbc.update("delete from credit_ledger");
    jdbc.update("delete from pass");
    jdbc.update("delete from session");
    jdbc.update("delete from account_identity");
    jdbc.update("delete from account_credential");
    jdbc.update("delete from account");
    jdbc.update("delete from guest");
    jdbc.update("delete from page_view_day");
    jdbc.update("delete from visitor_day");
  }

  static UUID account(String site, String email, Instant at) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into account (id, site, email, created_at) values (?, ?, ?, ?)",
        id,
        site,
        email,
        Timestamp.from(at));
    return id;
  }

  static void ledger(UUID account, int delta, String source, String reason, Instant at) {
    jdbc.update(
        "insert into credit_ledger (account_id, delta, source, reason, ref, created_at)"
            + " values (?, ?, ?, ?, ?, ?)",
        account,
        delta,
        source,
        reason,
        UUID.randomUUID().toString(),
        Timestamp.from(at));
  }

  static void session(UUID account, String site, Instant at) {
    jdbc.update(
        "insert into session (id, token_sha256, account_id, site, created_at, expires_at)"
            + " values (?, ?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        UUID.randomUUID().toString().getBytes(),
        account,
        site,
        Timestamp.from(at),
        Timestamp.from(at.plusSeconds(86_400)));
  }

  @Test
  void a_row_at_2359_vn_and_one_at_0001_vn_land_on_different_days_and_sites_stay_apart() {
    account("tuvi", "a@x.vn", LATE);
    account("tuvi", "b@x.vn", EARLY);
    account("astro", "a@x.vn", EARLY);

    DailyCounts counts = stats.daily(Metric.ACCOUNTS, Site.TUVI, SINCE);

    assertThat(counts.total()).isEqualTo(2);
    assertThat(counts.byDay())
        .containsEntry(TODAY, 1L)
        .containsEntry(TODAY.minusDays(1), 1L)
        .hasSize(2);
    assertThat(stats.daily(Metric.ACCOUNTS, Site.ASTRO, SINCE).total()).isEqualTo(1);
  }

  @Test
  void rows_before_the_history_start_count_in_the_total_only() {
    account("tuvi", "old@x.vn", SINCE.minusSeconds(1));

    DailyCounts counts = stats.daily(Metric.ACCOUNTS, Site.TUVI, SINCE);

    assertThat(counts.total()).isEqualTo(1);
    assertThat(counts.byDay()).isEmpty();
  }

  @Test
  void credits_sign_ins_passes_and_methods_are_counted_per_site() {
    UUID a = account("tuvi", "a@x.vn", EARLY);
    UUID b = account("tuvi", null, EARLY);
    UUID astro = account("astro", "c@x.vn", EARLY);
    ledger(a, 1, "CREDIT", "signup_bonus", EARLY);
    ledger(a, 5, "CREDIT", "purchase", EARLY);
    ledger(a, -1, "CREDIT", "consume", EARLY);
    ledger(a, -1, "CREDIT", "consume", EARLY);
    ledger(a, 1, "CREDIT", "refund", EARLY);
    ledger(a, -1, "PASS", "consume", EARLY);
    ledger(a, -2, "CREDIT", "reversal", EARLY);
    ledger(astro, 5, "CREDIT", "purchase", EARLY);
    session(a, "tuvi", EARLY);
    session(a, "tuvi", LATE);
    session(astro, "astro", EARLY);
    jdbc.update(
        "insert into account_identity (site, provider, subject, account_id) values"
            + " ('tuvi', 'google', 'g1', ?), ('tuvi', 'facebook', 'f1', ?)",
        a,
        a);
    jdbc.update(
        "insert into account_credential (account_id, username, password_hash, site)"
            + " values (?, 'tuan', 'x', 'tuvi')",
        b);
    UUID passOrder = UUID.randomUUID();
    jdbc.update(
        "insert into pass (id, account_id, kind, order_id, starts_at, ends_at)"
            + " values (?, ?, 'MONTH', ?, ?, ?)",
        UUID.randomUUID(),
        a,
        passOrder,
        Timestamp.from(EARLY.minusSeconds(60)),
        Timestamp.from(EARLY.plusSeconds(86_400)));

    assertThat(stats.daily(Metric.CREDITS_GRANTED, Site.TUVI, SINCE).total()).isEqualTo(6);
    assertThat(stats.daily(Metric.CREDITS_CONSUMED, Site.TUVI, SINCE).byDay())
        .containsEntry(TODAY, 1L);
    assertThat(stats.daily(Metric.CREDITS_REVERSED, Site.TUVI, SINCE).total()).isEqualTo(2);
    assertThat(stats.outstandingCredits(Site.TUVI)).isEqualTo(3);
    assertThat(stats.daily(Metric.SIGN_INS, Site.TUVI, SINCE).total()).isEqualTo(2);
    assertThat(stats.activePasses(Site.TUVI, EARLY)).isEqualTo(1);
    assertThat(stats.activePasses(Site.TUVI, EARLY.plusSeconds(90_000))).isZero();
    assertThat(stats.accountsByMethod(Site.TUVI))
        .containsEntry("google", 1L)
        .containsEntry("facebook", 1L)
        .containsEntry("password", 1L)
        .containsEntry("email_only", 0L);
    assertThat(stats.accountsByMethod(Site.ASTRO)).containsEntry("email_only", 1L);
  }

  @Test
  void shares_and_profiles_are_scoped_through_the_owner() {
    UUID a = account("tuvi", "a@x.vn", EARLY);
    UUID guest = UUID.randomUUID();
    jdbc.update("insert into guest (id, site) values (?, 'astro')", guest);
    UUID profile = UUID.randomUUID();
    jdbc.update(
        "insert into chart_profile (id, account_id, label, birth_enc, key_id, calendar)"
            + " values (?, ?, 'Me', ?, 1, 'VN')",
        profile,
        a,
        new byte[] {1});
    jdbc.update(
        "insert into chart_profile (id, guest_id, label, birth_enc, key_id, calendar)"
            + " values (?, ?, 'G', ?, 1, 'VN')",
        UUID.randomUUID(),
        guest,
        new byte[] {1});
    jdbc.update(
        "insert into profile_share (id, profile_id, created_at) values ('s1', ?, ?)",
        profile,
        Timestamp.from(EARLY));

    assertThat(stats.savedProfiles(Site.TUVI)).isEqualTo(1);
    assertThat(stats.savedProfiles(Site.ASTRO)).isEqualTo(1);
    assertThat(stats.daily(Metric.SHARES, Site.TUVI, SINCE).byDay()).containsEntry(TODAY, 1L);
    assertThat(stats.profiles(a)).isEqualTo(1);
    assertThat(stats.shares(a)).isEqualTo(1);
  }

  @Test
  void account_search_matches_email_username_display_name_or_id_and_escapes_wildcards() {
    UUID a = account("tuvi", "Tuan.Nguyen@x.vn", LATE);
    UUID b = account("tuvi", null, EARLY);
    jdbc.update("update account set display_name = 'Bà 50% Lan' where id = ?", b);
    jdbc.update(
        "insert into account_credential (account_id, username, password_hash, pending_email,"
            + " site) values (?, 'lan_b', 'x', 'lan@pending.vn', 'tuvi')",
        b);
    account("astro", "tuan.nguyen@x.vn", EARLY);
    ledger(a, 3, "CREDIT", "purchase", EARLY);
    session(a, "tuvi", EARLY);

    assertThat(stats.findAccounts(Site.TUVI, null, null, 0, 10))
        .extracting(AccountSummary::id)
        .containsExactly(b, a);
    assertThat(stats.findAccounts(Site.TUVI, "TUAN", null, 0, 10))
        .extracting(AccountSummary::id)
        .containsExactly(a);
    assertThat(stats.findAccounts(Site.TUVI, "pending", null, 0, 10)).hasSize(1);
    assertThat(stats.findAccounts(Site.TUVI, "LAN_B", null, 0, 10)).hasSize(1);
    assertThat(stats.findAccounts(Site.TUVI, "50%", null, 0, 10)).hasSize(1);
    assertThat(stats.findAccounts(Site.TUVI, "5_%", null, 0, 10)).isEmpty();
    assertThat(stats.findAccounts(Site.TUVI, a.toString(), a, 0, 10))
        .extracting(AccountSummary::id)
        .containsExactly(a);
    assertThat(stats.findAccounts(Site.TUVI, null, null, 1, 10)).hasSize(1);

    AccountSummary found = stats.findAccount(Site.TUVI, a).orElseThrow();
    assertThat(found.balance()).isEqualTo(3);
    assertThat(found.lastSignInAt()).isEqualTo(EARLY);
    assertThat(found.methods()).containsExactly("email_only");
    assertThat(stats.findAccount(Site.TUVI, b).orElseThrow().methods()).containsExactly("password");
    assertThat(stats.findAccount(Site.ASTRO, a)).isEmpty();
    assertThat(stats.ledger(a, 50)).hasSize(1);
  }

  @Test
  void page_views_add_up_visitors_dedupe_and_old_rows_are_purged() {
    pageViews.addViews(
        Site.TUVI,
        List.of(
            new PageViewRow(TODAY, "/vi", "google", "mobile", 3),
            new PageViewRow(TODAY, "/vi/la-so", "(truc tiep)", "desktop", 1)));
    pageViews.addViews(Site.TUVI, List.of(new PageViewRow(TODAY, "/vi", "google", "mobile", 2)));
    pageViews.addViews(Site.ASTRO, List.of(new PageViewRow(TODAY, "/en", "google", "mobile", 9)));
    String h = "b".repeat(64);
    pageViews.addVisitors(Site.TUVI, List.of(new VisitorRow(TODAY, h)));
    pageViews.addVisitors(
        Site.TUVI, List.of(new VisitorRow(TODAY, h), new VisitorRow(TODAY.minusDays(1), h)));
    pageViews.addViews(
        Site.TUVI, List.of(new PageViewRow(TODAY.minusDays(401), "/vi", "google", "mobile", 7)));
    pageViews.addVisitors(Site.TUVI, List.of(new VisitorRow(TODAY.minusDays(36), h)));

    LocalDate since = TODAY.minusDays(59);
    assertThat(pageViews.views(Site.TUVI, since).byDay()).containsEntry(TODAY, 6L);
    assertThat(pageViews.views(Site.TUVI, since).total()).isEqualTo(13);
    assertThat(pageViews.visitors(Site.TUVI, since).byDay())
        .containsEntry(TODAY, 1L)
        .containsEntry(TODAY.minusDays(1), 1L);
    assertThat(pageViews.top(Site.TUVI, PageViewPort.Dimension.PATH, TODAY.minusDays(29), 15))
        .containsExactly(new Ranked("/vi", 5), new Ranked("/vi/la-so", 1));
    assertThat(pageViews.top(Site.TUVI, PageViewPort.Dimension.REFERRER, TODAY, 1))
        .containsExactly(new Ranked("google", 5));
    assertThat(pageViews.devices(Site.TUVI, TODAY)).containsEntry("mobile", 5L);

    assertThat(pageViews.deleteVisitorsBefore(TODAY.minusDays(35))).isEqualTo(1);
    assertThat(pageViews.deleteViewsBefore(TODAY.minusDays(400))).isEqualTo(1);
    assertThat(pageViews.views(Site.TUVI, since).total()).isEqualTo(6);
  }
}
