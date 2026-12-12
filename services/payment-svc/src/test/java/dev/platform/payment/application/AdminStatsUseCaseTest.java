package dev.platform.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.payment.application.AdminStatsPort.Metric;
import dev.platform.payment.application.AdminStatsPort.ProductRow;
import dev.platform.payment.domain.Money;
import dev.platform.payment.domain.Order;
import dev.platform.payment.domain.OrderCode;
import dev.platform.payment.domain.Provider;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.StatWindow;
import dev.platform.starter.stats.VnDays;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AdminStatsUseCaseTest {

  static final Instant NOW = Instant.parse("2026-12-11T01:00:00Z");
  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

  final FakePort port = new FakePort();
  final AdminStatsUseCase useCase = new AdminStatsUseCase(port, Clock.fixed(NOW, ZoneOffset.UTC));

  static Order order(Instant createdAt) {
    return Order.create(
        UUID.randomUUID(),
        new OrderCode("TV" + Math.abs(createdAt.hashCode() % 100000)),
        UUID.randomUUID(),
        "tuvi",
        "CREDIT_5",
        null,
        Money.of("119000", "VND"),
        Provider.SEPAY,
        createdAt,
        Duration.ofMinutes(30));
  }

  @Test
  void site_defaults_to_tuvi_and_rejects_anything_else() {
    assertThat(AdminStatsUseCase.site(null)).isEqualTo("tuvi");
    assertThat(AdminStatsUseCase.site("")).isEqualTo("tuvi");
    assertThat(AdminStatsUseCase.site("astro")).isEqualTo("astro");
    assertThatThrownBy(() -> AdminStatsUseCase.site("TUVI"))
        .isInstanceOf(OrderValidationException.class);
  }

  @Test
  void stats_windows_series_and_the_30_day_cutoffs_are_vn_days() {
    port.counts = Map.of(Metric.REVENUE_VND, new DailyCounts(238000, Map.of(TODAY, 119000L)));

    AdminStatsUseCase.Stats stats = useCase.stats("tuvi");

    assertThat(stats.revenueVnd()).isEqualTo(new StatWindow(238000L, 119000, 119000, 119000, 0, 0));
    assertThat(stats.paidOrders()).isEqualTo(new StatWindow(0L, 0, 0, 0, 0, 0));
    assertThat(stats.revenueSeries()).hasSize(30);
    assertThat(stats.paidOrdersSeries()).hasSize(30);
    assertThat(stats.pendingOrders()).isEqualTo(2);
    assertThat(stats.expiredOrdersD30()).isEqualTo(1);
    assertThat(stats.byProductD30()).containsExactly(new ProductRow("CREDIT_5", 1, 119000));
    assertThat(port.since).isEqualTo(VnDays.historyStart(TODAY));
    assertThat(port.d30).isEqualTo(VnDays.start(TODAY.minusDays(29)));
    assertThat(port.now).isEqualTo(NOW);
  }

  @Test
  void orders_page_by_20_and_show_expired_pending_orders_as_expired() {
    IntStream.range(0, 21).forEach(i -> port.orders.add(order(NOW.minusSeconds(3600L + i))));
    port.orders.set(0, order(NOW.minusSeconds(60)));

    AdminStatsUseCase.OrderPage first = useCase.orders("tuvi", null, 1);
    AdminStatsUseCase.OrderPage second = useCase.orders("tuvi", UUID.randomUUID(), 2);

    assertThat(first.items()).hasSize(20);
    assertThat(first.hasMore()).isTrue();
    assertThat(first.items().get(0).status()).isEqualTo("PENDING");
    assertThat(first.items().get(1).status()).isEqualTo("EXPIRED");
    assertThat(second.items()).hasSize(1);
    assertThat(second.hasMore()).isFalse();
    assertThat(port.accountId).isNotNull();
    assertThatThrownBy(() -> useCase.orders("tuvi", null, 0))
        .isInstanceOf(OrderValidationException.class);
  }

  static final class FakePort implements AdminStatsPort {
    Map<Metric, DailyCounts> counts = Map.of();
    final List<Order> orders = new ArrayList<>();
    Instant since;
    Instant d30;
    Instant now;
    UUID accountId;

    @Override
    public DailyCounts daily(Metric metric, String site, Instant since) {
      this.since = since;
      return counts.getOrDefault(metric, DailyCounts.empty());
    }

    @Override
    public long pendingOrders(String site, Instant now) {
      this.now = now;
      return 2;
    }

    @Override
    public long expiredOrders(String site, Instant now, Instant createdSince) {
      d30 = createdSince;
      return 1;
    }

    @Override
    public List<ProductRow> byProduct(String site, Instant since) {
      return List.of(new ProductRow("CREDIT_5", 1, 119000));
    }

    @Override
    public List<Order> orders(String site, UUID accountId, int offset, int limit) {
      this.accountId = accountId;
      return orders.subList(
          Math.min(offset, orders.size()), Math.min(offset + limit, orders.size()));
    }
  }
}
