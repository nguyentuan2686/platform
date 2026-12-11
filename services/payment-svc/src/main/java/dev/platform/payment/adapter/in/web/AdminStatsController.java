package dev.platform.payment.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.payment.application.AdminStatsUseCase;
import dev.platform.payment.application.OrderValidationException;
import dev.platform.payment.application.OrderView;
import dev.platform.payment.domain.Order;
import dev.platform.starter.stats.SeriesPoint;
import dev.platform.starter.stats.StatWindow;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The owner's read-only revenue statistics and order list; guarded by {@link AdminTokenFilter}. The
 * site comes from the {@code site} query parameter ({@code tuvi} by default).
 */
@RestController
public class AdminStatsController {

  private final AdminStatsUseCase stats;

  public AdminStatsController(AdminStatsUseCase stats) {
    this.stats = stats;
  }

  public record ProductBody(
      @JsonProperty("product_code") String productCode,
      long orders,
      @JsonProperty("revenue_vnd") long revenueVnd) {}

  public record SeriesBody(
      @JsonProperty("revenue_vnd") List<SeriesPoint> revenueVnd,
      @JsonProperty("paid_orders") List<SeriesPoint> paidOrders) {}

  public record StatsBody(
      @JsonProperty("revenue_vnd") StatWindow revenueVnd,
      @JsonProperty("revenue_usd_cents") StatWindow revenueUsdCents,
      @JsonProperty("paid_orders") StatWindow paidOrders,
      @JsonProperty("pending_orders") long pendingOrders,
      @JsonProperty("expired_orders_d30") long expiredOrdersD30,
      StatWindow refunds,
      @JsonProperty("by_product_d30") List<ProductBody> byProductD30,
      SeriesBody series) {}

  public record OrderBody(
      UUID id,
      String code,
      @JsonProperty("account_id") UUID accountId,
      @JsonProperty("product_code") String productCode,
      String amount,
      String currency,
      String status,
      @JsonProperty("created_at") Instant createdAt,
      @JsonProperty("paid_at") Instant paidAt) {

    static OrderBody from(OrderView view) {
      Order o = view.order();
      return new OrderBody(
          o.id(),
          o.code().value(),
          o.accountId(),
          o.productCode(),
          o.amount().toPlainString(),
          o.amount().currency(),
          view.status(),
          o.createdAt(),
          o.paidAt());
    }
  }

  public record OrderListBody(
      List<OrderBody> items, int page, @JsonProperty("has_more") boolean hasMore) {}

  @GetMapping("/admin/stats")
  StatsBody stats(@RequestParam(value = "site", required = false) String site) {
    AdminStatsUseCase.Stats s = stats.stats(AdminStatsUseCase.site(site));
    return new StatsBody(
        s.revenueVnd(),
        s.revenueUsdCents(),
        s.paidOrders(),
        s.pendingOrders(),
        s.expiredOrdersD30(),
        s.refunds(),
        s.byProductD30().stream()
            .map(p -> new ProductBody(p.productCode(), p.orders(), p.revenueVnd()))
            .toList(),
        new SeriesBody(s.revenueSeries(), s.paidOrdersSeries()));
  }

  @GetMapping("/admin/orders")
  OrderListBody orders(
      @RequestParam(value = "site", required = false) String site,
      @RequestParam(value = "account_id", required = false) String accountId,
      @RequestParam(value = "page", required = false) String page) {
    AdminStatsUseCase.OrderPage result =
        stats.orders(AdminStatsUseCase.site(site), accountId(accountId), page(page));
    return new OrderListBody(
        result.items().stream().map(OrderBody::from).toList(), result.page(), result.hasMore());
  }

  private static UUID accountId(String raw) {
    if (raw == null || raw.isEmpty()) {
      return null;
    }
    try {
      return UUID.fromString(raw);
    } catch (IllegalArgumentException e) {
      throw new OrderValidationException("account_id", "must be a UUID");
    }
  }

  private static int page(String raw) {
    if (raw == null || raw.isEmpty()) {
      return 1;
    }
    if (!raw.matches("\\d{1,5}")) {
      throw new OrderValidationException("page", "must be a positive number");
    }
    return Integer.parseInt(raw);
  }
}
