package dev.platform.payment.application;

import dev.platform.payment.application.AdminStatsPort.Metric;
import dev.platform.payment.application.AdminStatsPort.ProductRow;
import dev.platform.payment.domain.Order;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.SeriesPoint;
import dev.platform.starter.stats.StatWindow;
import dev.platform.starter.stats.VnDays;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The owner's read-only revenue view: KPI windows over Vietnam days and a paged order list. Orders
 * show EXPIRED when PENDING past their payment window, as on the customer's own order page.
 */
public class AdminStatsUseCase {

  public static final int PAGE_SIZE = 20;
  public static final int MAX_PAGE = 10_000;
  private static final Set<String> SITES = Set.of("tuvi", "astro");

  public record Stats(
      StatWindow revenueVnd,
      StatWindow revenueUsdCents,
      StatWindow paidOrders,
      long pendingOrders,
      long expiredOrdersD30,
      StatWindow refunds,
      List<ProductRow> byProductD30,
      List<SeriesPoint> revenueSeries,
      List<SeriesPoint> paidOrdersSeries) {}

  public record OrderPage(List<OrderView> items, int page, boolean hasMore) {}

  private final AdminStatsPort port;
  private final Clock clock;

  public AdminStatsUseCase(AdminStatsPort port, Clock clock) {
    this.port = port;
    this.clock = clock;
  }

  /** {@code tuvi} (also for null or empty) or {@code astro}; anything else is a 400. */
  public static String site(String raw) {
    if (raw == null || raw.isEmpty()) {
      return "tuvi";
    }
    if (!SITES.contains(raw)) {
      throw new OrderValidationException("site", "must be tuvi or astro");
    }
    return raw;
  }

  public Stats stats(String site) {
    Instant now = clock.instant();
    LocalDate today = VnDays.today(clock);
    Instant since = VnDays.historyStart(today);
    Instant d30 = VnDays.start(VnDays.d30Start(today));
    Map<Metric, DailyCounts> m = new EnumMap<>(Metric.class);
    for (Metric metric : Metric.values()) {
      m.put(metric, port.daily(metric, site, since));
    }
    return new Stats(
        m.get(Metric.REVENUE_VND).window(today),
        m.get(Metric.REVENUE_USD_CENTS).window(today),
        m.get(Metric.PAID_ORDERS).window(today),
        port.pendingOrders(site, now),
        port.expiredOrders(site, now, d30),
        m.get(Metric.REFUNDS).window(today),
        port.byProduct(site, d30),
        m.get(Metric.REVENUE_VND).series(today),
        m.get(Metric.PAID_ORDERS).series(today));
  }

  /** 20 orders per 1-based page, newest first, optionally of one account. */
  public OrderPage orders(String site, UUID accountId, int page) {
    if (page < 1 || page > MAX_PAGE) {
      throw new OrderValidationException("page", "must be 1 to " + MAX_PAGE);
    }
    Instant now = clock.instant();
    List<Order> rows = port.orders(site, accountId, (page - 1) * PAGE_SIZE, PAGE_SIZE + 1);
    boolean more = rows.size() > PAGE_SIZE;
    List<OrderView> items =
        (more ? rows.subList(0, PAGE_SIZE) : rows)
            .stream().map(o -> new OrderView(o, o.viewStatus(now))).toList();
    return new OrderPage(items, page, more);
  }
}
