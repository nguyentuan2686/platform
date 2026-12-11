package dev.platform.payment.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.payment.application.AdminStatsPort.Metric;
import dev.platform.payment.application.AdminStatsPort.ProductRow;
import dev.platform.payment.domain.Order;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.VnDays;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Revenue, refunds and the admin order list against real Postgres and the migrations. */
class JdbcAdminStatsRepositoryIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);
  static final Instant NOW = Instant.parse("2026-12-11T05:00:00Z");
  // 2026-12-10 23:59 VN and 2026-12-11 00:01 VN
  static final Instant LATE = Instant.parse("2026-12-10T16:59:00Z");
  static final Instant EARLY = Instant.parse("2026-12-10T17:01:00Z");
  static final Instant SINCE = VnDays.historyStart(TODAY);

  static JdbcTemplate jdbc;
  static JdbcAdminStatsRepository repo;
  static int seq;

  @BeforeAll
  static void migrate() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
    jdbc = new JdbcTemplate(ds);
    repo = new JdbcAdminStatsRepository(JdbcClient.create(ds));
  }

  @BeforeEach
  void clean() {
    jdbc.update("delete from refund_request");
    jdbc.update("delete from provider_transaction");
    jdbc.update("delete from orders");
  }

  static UUID order(
      String site,
      String product,
      String amount,
      String currency,
      String status,
      Instant created,
      Instant paid,
      UUID account) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "insert into orders (id, code, account_id, site, product_code, amount, currency, provider,"
            + " status, created_at, expires_at, paid_at) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        id,
        "TV" + (++seq),
        account,
        site,
        product,
        new BigDecimal(amount),
        currency,
        currency.equals("VND") ? "SEPAY" : "PAYPAL",
        status,
        Timestamp.from(created),
        Timestamp.from(created.plusSeconds(1800)),
        paid == null ? null : Timestamp.from(paid));
    return id;
  }

  @Test
  void revenue_counts_paid_refund_requested_and_refunded_orders_by_vn_paid_day() {
    UUID account = UUID.randomUUID();
    order("tuvi", "CREDIT_5", "119000", "VND", "PAID", LATE, LATE, account);
    order("tuvi", "CREDIT_1", "29000", "VND", "REFUND_REQUESTED", EARLY, EARLY, account);
    UUID refunded = order("tuvi", "CREDIT_1", "29000", "VND", "REFUNDED", EARLY, EARLY, account);
    order("tuvi", "CREDIT_5", "4.99", "USD", "PAID", EARLY, EARLY, account);
    order("tuvi", "CREDIT_5", "119000", "VND", "PENDING", NOW, null, account);
    order("astro", "CREDIT_5", "119000", "VND", "PAID", EARLY, EARLY, account);
    jdbc.update(
        "insert into refund_request (id, order_id, provider, amount, currency, status,"
            + " created_at, completed_at) values (?, ?, 'SEPAY', 29000, 'VND', 'DONE', ?, ?)",
        UUID.randomUUID(),
        refunded,
        Timestamp.from(EARLY),
        Timestamp.from(EARLY));

    DailyCounts vnd = repo.daily(Metric.REVENUE_VND, "tuvi", SINCE);
    assertThat(vnd.total()).isEqualTo(177000);
    assertThat(vnd.byDay()).containsEntry(TODAY, 58000L).containsEntry(TODAY.minusDays(1), 119000L);
    assertThat(repo.daily(Metric.REVENUE_USD_CENTS, "tuvi", SINCE).total()).isEqualTo(499);
    assertThat(repo.daily(Metric.PAID_ORDERS, "tuvi", SINCE).byDay()).containsEntry(TODAY, 3L);
    assertThat(repo.daily(Metric.REFUNDS, "tuvi", SINCE).byDay()).containsEntry(TODAY, 1L);
    assertThat(repo.daily(Metric.REFUNDS, "astro", SINCE).total()).isZero();
    assertThat(repo.byProduct("tuvi", VnDays.start(TODAY)))
        .containsExactly(new ProductRow("CREDIT_1", 2, 58000), new ProductRow("CREDIT_5", 1, 0));
  }

  @Test
  void pending_and_expired_orders_follow_the_payment_window() {
    UUID account = UUID.randomUUID();
    order("tuvi", "CREDIT_5", "119000", "VND", "PENDING", NOW.minusSeconds(60), null, account);
    order("tuvi", "CREDIT_5", "119000", "VND", "PENDING", NOW.minusSeconds(7200), null, account);
    order(
        "tuvi",
        "CREDIT_5",
        "119000",
        "VND",
        "PENDING",
        NOW.minusSeconds(40L * 86_400),
        null,
        account);

    assertThat(repo.pendingOrders("tuvi", NOW)).isEqualTo(1);
    assertThat(repo.expiredOrders("tuvi", NOW, VnDays.start(TODAY.minusDays(29)))).isEqualTo(1);
    assertThat(repo.pendingOrders("astro", NOW)).isZero();
  }

  @Test
  void orders_are_newest_first_paged_and_filtered_by_account() {
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    UUID older = order("tuvi", "CREDIT_1", "29000", "VND", "PAID", LATE, LATE, a);
    UUID newer = order("tuvi", "CREDIT_5", "119000", "VND", "PENDING", EARLY, null, a);
    order("tuvi", "CREDIT_5", "119000", "VND", "PENDING", NOW, null, b);
    order("astro", "CREDIT_5", "119000", "VND", "PENDING", NOW, null, a);

    assertThat(repo.orders("tuvi", a, 0, 10)).extracting(Order::id).containsExactly(newer, older);
    assertThat(repo.orders("tuvi", null, 0, 10)).hasSize(3);
    assertThat(repo.orders("tuvi", null, 2, 10)).extracting(Order::id).containsExactly(older);
  }
}
