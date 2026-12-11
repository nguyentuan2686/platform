package dev.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.application.PageViewUseCase.PageViewRow;
import dev.platform.identity.application.PageViewUseCase.VisitorRow;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.StatWindow;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class PageViewUseCaseTest {

  // 2026-12-11 08:00 VN
  static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T01:00:00Z"), ZoneOffset.UTC);
  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);
  static final String HASH = "a".repeat(64);

  final FakePageViews port = new FakePageViews();
  final PageViewUseCase useCase =
      new PageViewUseCase(port, CLOCK, TransactionOperations.withoutTransaction());

  static PageViewRow view(String path) {
    return new PageViewRow(TODAY, path, "google", "mobile", 1);
  }

  @Test
  void a_valid_batch_is_stored_with_duplicate_keys_merged() {
    useCase.record(
        Site.TUVI,
        List.of(view("/vi"), view("/vi"), new PageViewRow(TODAY, "/vi", "google", "desktop", 4)),
        List.of(new VisitorRow(TODAY, HASH), new VisitorRow(TODAY, HASH)));

    assertThat(port.views)
        .containsExactlyInAnyOrder(
            new PageViewRow(TODAY, "/vi", "google", "mobile", 2),
            new PageViewRow(TODAY, "/vi", "google", "desktop", 4));
    assertThat(port.visitors).containsExactly(new VisitorRow(TODAY, HASH));
    assertThat(port.site).isEqualTo(Site.TUVI);
  }

  @Test
  void rows_reach_the_store_in_key_order() {
    String low = "0".repeat(64);
    useCase.record(
        Site.TUVI,
        List.of(view("/vi/b"), view("/vi/a")),
        List.of(new VisitorRow(TODAY, HASH), new VisitorRow(TODAY, low)));

    assertThat(port.views).extracting(PageViewRow::path).containsExactly("/vi/a", "/vi/b");
    assertThat(port.visitors).extracting(VisitorRow::hash).containsExactly(low, HASH);
  }

  @Test
  void null_lists_are_empty_batches() {
    useCase.record(Site.ASTRO, null, null);

    assertThat(port.views).isEmpty();
    assertThat(port.visitors).isEmpty();
  }

  @Test
  void days_outside_today_minus_2_to_today_plus_1_are_refused() {
    useCase.record(
        Site.TUVI,
        List.of(new PageViewRow(TODAY.minusDays(2), "/vi", "x", "tablet", 1)),
        List.of(new VisitorRow(TODAY.plusDays(1), HASH)));

    assertField(List.of(new PageViewRow(TODAY.minusDays(3), "/vi", "x", "mobile", 1)), null, "day");
    assertField(null, List.of(new VisitorRow(TODAY.plusDays(2), HASH)), "day");
    assertField(List.of(new PageViewRow(null, "/vi", "x", "mobile", 1)), null, "day");
  }

  @Test
  void each_field_rule_is_enforced() {
    assertField(List.of(view("vi")), null, "path");
    assertField(List.of(view("/" + "a".repeat(200))), null, "path");
    assertField(List.of(view("/vi\n")), null, "path");
    assertField(List.of(view(null)), null, "path");
    assertField(
        List.of(new PageViewRow(TODAY, "/vi", "r".repeat(61), "mobile", 1)), null, "referrer");
    assertField(List.of(new PageViewRow(TODAY, "/vi", "", "mobile", 1)), null, "referrer");
    assertField(List.of(new PageViewRow(TODAY, "/vi", "x", "phone", 1)), null, "device");
    assertField(List.of(new PageViewRow(TODAY, "/vi", "x", "mobile", 0)), null, "count");
    assertField(List.of(new PageViewRow(TODAY, "/vi", "x", "mobile", 100_001)), null, "count");
    assertField(null, List.of(new VisitorRow(TODAY, "A".repeat(64))), "hash");
    assertField(null, List.of(new VisitorRow(TODAY, "a".repeat(63))), "hash");
    assertField(null, List.of(new VisitorRow(TODAY, null)), "hash");
  }

  @Test
  void batch_sizes_are_capped() {
    List<PageViewRow> views = new ArrayList<>(Collections.nCopies(501, view("/vi")));
    List<VisitorRow> visitors =
        new ArrayList<>(Collections.nCopies(5001, new VisitorRow(TODAY, HASH)));

    assertField(views, null, "views");
    assertField(null, visitors, "visitors");
    useCase.record(Site.TUVI, views.subList(0, 500), visitors.subList(0, 5000));
  }

  private void assertField(List<PageViewRow> views, List<VisitorRow> visitors, String field) {
    assertThatThrownBy(() -> useCase.record(Site.TUVI, views, visitors))
        .isInstanceOfSatisfying(
            InvalidAdminRequestException.class, e -> assertThat(e.field()).endsWith(field));
  }

  @Test
  void traffic_has_windows_series_top_lists_and_all_three_devices() {
    port.viewCounts = new DailyCounts(12, Map.of(TODAY, 5L));
    port.visitorCounts = new DailyCounts(99, Map.of(TODAY, 2L));

    PageViewUseCase.Traffic traffic = useCase.traffic(Site.TUVI);

    assertThat(traffic.views()).isEqualTo(new StatWindow(12L, 5, 5, 5, 0, 0));
    assertThat(traffic.visitors().total()).isNull();
    assertThat(traffic.visitors().today()).isEqualTo(2);
    assertThat(traffic.viewSeries()).hasSize(30);
    assertThat(traffic.visitorSeries()).hasSize(30);
    assertThat(traffic.devices()).containsOnlyKeys("mobile", "tablet", "desktop");
    assertThat(traffic.devices().get("mobile")).isEqualTo(7);
    assertThat(traffic.devices().get("tablet")).isZero();
    assertThat(traffic.topPages()).extracting(PageViewUseCase.Ranked::key).containsExactly("/vi");
    assertThat(port.lastSince).isEqualTo(TODAY.minusDays(29));
    assertThat(port.lastLimit).isEqualTo(15);
  }

  @Test
  void purge_keeps_35_days_of_visitors_and_400_days_of_views() {
    useCase.purge();

    assertThat(port.visitorsBefore).isEqualTo(TODAY.minusDays(35));
    assertThat(port.viewsBefore).isEqualTo(TODAY.minusDays(400));
  }

  static final class FakePageViews implements PageViewPort {
    final List<PageViewRow> views = new ArrayList<>();
    final List<VisitorRow> visitors = new ArrayList<>();
    Site site;
    DailyCounts viewCounts = DailyCounts.empty();
    DailyCounts visitorCounts = DailyCounts.empty();
    LocalDate lastSince;
    int lastLimit;
    LocalDate visitorsBefore;
    LocalDate viewsBefore;

    @Override
    public void addViews(Site site, List<PageViewRow> rows) {
      this.site = site;
      views.addAll(rows);
    }

    @Override
    public void addVisitors(Site site, List<VisitorRow> rows) {
      this.site = site;
      visitors.addAll(rows);
    }

    @Override
    public DailyCounts views(Site site, LocalDate since) {
      return viewCounts;
    }

    @Override
    public DailyCounts visitors(Site site, LocalDate since) {
      return visitorCounts;
    }

    @Override
    public List<PageViewUseCase.Ranked> top(
        Site site, PageViewPort.Dimension dimension, LocalDate since, int limit) {
      lastSince = since;
      lastLimit = limit;
      return List.of(new PageViewUseCase.Ranked("/vi", 3));
    }

    @Override
    public Map<String, Long> devices(Site site, LocalDate since) {
      return Map.of("mobile", 7L);
    }

    @Override
    public int deleteVisitorsBefore(LocalDate day) {
      visitorsBefore = day;
      return 0;
    }

    @Override
    public int deleteViewsBefore(LocalDate day) {
      viewsBefore = day;
      return 0;
    }
  }
}
