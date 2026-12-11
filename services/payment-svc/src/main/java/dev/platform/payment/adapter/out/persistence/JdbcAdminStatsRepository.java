package dev.platform.payment.adapter.out.persistence;

import dev.platform.payment.application.AdminStatsPort;
import dev.platform.payment.domain.Order;
import dev.platform.starter.stats.DailyCounts;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Read-only aggregates over orders and refund_request; days are Vietnam days. */
public class JdbcAdminStatsRepository implements AdminStatsPort {

  private static final String PAID = "o.status in ('PAID', 'REFUND_REQUESTED', 'REFUNDED')";

  /** {@code from ... where ...} binding {@code :site}, the value and the timestamp of a metric. */
  private record Query(String fromWhere, String value, String ts) {}

  private static final Map<Metric, Query> QUERIES =
      Map.of(
          Metric.REVENUE_VND,
          new Query(
              "from orders o where o.site = :site and " + PAID + " and o.currency = 'VND'",
              "coalesce(sum(o.amount), 0)::bigint",
              "o.paid_at"),
          Metric.REVENUE_USD_CENTS,
          new Query(
              "from orders o where o.site = :site and " + PAID + " and o.currency = 'USD'",
              "coalesce(round(sum(o.amount) * 100), 0)::bigint",
              "o.paid_at"),
          Metric.PAID_ORDERS,
          new Query(
              "from orders o where o.site = :site and " + PAID + " and o.paid_at is not null",
              "count(*)",
              "o.paid_at"),
          Metric.REFUNDS,
          new Query(
              "from refund_request r join orders o on o.id = r.order_id"
                  + " where o.site = :site and r.status = 'DONE' and r.completed_at is not null",
              "count(*)",
              "r.completed_at"));

  private final JdbcClient jdbc;

  public JdbcAdminStatsRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public DailyCounts daily(Metric metric, String site, Instant since) {
    Query q = QUERIES.get(metric);
    Map<LocalDate, Long> byDay = new HashMap<>();
    jdbc.sql(
            "select ("
                + q.ts()
                + " at time zone 'Asia/Ho_Chi_Minh')::date as day, "
                + q.value()
                + " as n "
                + q.fromWhere()
                + " and "
                + q.ts()
                + " >= :since group by 1")
        .param("site", site)
        .param("since", Timestamps.toDb(since))
        .query(
            (RowCallbackHandler)
                rs -> byDay.put(rs.getObject("day", LocalDate.class), rs.getLong("n")));
    long total =
        jdbc.sql("select " + q.value() + " " + q.fromWhere())
            .param("site", site)
            .query(Long.class)
            .single();
    return new DailyCounts(total, byDay);
  }

  @Override
  public long pendingOrders(String site, Instant now) {
    return jdbc.sql(
            "select count(*) from orders where site = :site and status = 'PENDING'"
                + " and expires_at >= :now")
        .param("site", site)
        .param("now", Timestamps.toDb(now))
        .query(Long.class)
        .single();
  }

  @Override
  public long expiredOrders(String site, Instant now, Instant createdSince) {
    return jdbc.sql(
            "select count(*) from orders where site = :site and status = 'PENDING'"
                + " and expires_at < :now and created_at >= :since")
        .param("site", site)
        .param("now", Timestamps.toDb(now))
        .param("since", Timestamps.toDb(createdSince))
        .query(Long.class)
        .single();
  }

  @Override
  public List<ProductRow> byProduct(String site, Instant since) {
    return jdbc.sql(
            "select o.product_code, count(*) as n,"
                + " coalesce(sum(o.amount) filter (where o.currency = 'VND'), 0)::bigint as vnd"
                + " from orders o where o.site = :site and "
                + PAID
                + " and o.paid_at >= :since group by o.product_code order by n desc, 1")
        .param("site", site)
        .param("since", Timestamps.toDb(since))
        .query((rs, i) -> new ProductRow(rs.getString(1), rs.getLong("n"), rs.getLong("vnd")))
        .list();
  }

  @Override
  public List<Order> orders(String site, UUID accountId, int offset, int limit) {
    String where = accountId == null ? "" : " and account_id = :accountId";
    JdbcClient.StatementSpec spec =
        jdbc.sql(
                "select "
                    + JdbcOrderRepository.COLUMNS
                    + " from orders where site = :site"
                    + where
                    + " order by created_at desc, id desc limit :limit offset :offset")
            .param("site", site)
            .param("limit", limit)
            .param("offset", offset);
    if (accountId != null) {
      spec = spec.param("accountId", accountId);
    }
    return spec.query(JdbcOrderRepository::map).list();
  }
}
