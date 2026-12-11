package dev.platform.payment.application;

import dev.platform.payment.domain.Order;
import dev.platform.starter.stats.DailyCounts;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read-only aggregates over orders and refund requests of one site, for the owner. */
public interface AdminStatsPort {

  /** A metric per Vietnam day. Paid = PAID, REFUND_REQUESTED or REFUNDED, by {@code paid_at}. */
  enum Metric {
    /** Sum of the VND amounts of paid orders. */
    REVENUE_VND,
    /** Sum of the USD amounts of paid orders, in cents. */
    REVENUE_USD_CENTS,
    /** Paid orders, any currency. */
    PAID_ORDERS,
    /** Refund requests completed, by {@code completed_at}. */
    REFUNDS
  }

  /** One product's paid orders since a time: count and VND revenue. */
  record ProductRow(String productCode, long orders, long revenueVnd) {}

  DailyCounts daily(Metric metric, String site, Instant since);

  /** PENDING orders still inside their payment window. */
  long pendingOrders(String site, Instant now);

  /** PENDING orders past their window, created at or after {@code createdSince}. */
  long expiredOrders(String site, Instant now, Instant createdSince);

  /** Paid orders per product since {@code since}, most orders first. */
  List<ProductRow> byProduct(String site, Instant since);

  /** Orders newest first, optionally of one account. */
  List<Order> orders(String site, UUID accountId, int offset, int limit);
}
