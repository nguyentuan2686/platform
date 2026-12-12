package dev.platform.starter.stats;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DailyCountsTest {

  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

  @Test
  void vn_today_flips_at_vn_midnight_not_utc_midnight() {
    // 16:59 UTC = 23:59 VN on the 10th; 17:01 UTC = 00:01 VN on the 11th
    Clock before = Clock.fixed(Instant.parse("2026-12-10T16:59:00Z"), ZoneOffset.UTC);
    Clock after = Clock.fixed(Instant.parse("2026-12-10T17:01:00Z"), ZoneOffset.UTC);

    assertThat(VnDays.today(before)).isEqualTo(LocalDate.of(2026, 12, 10));
    assertThat(VnDays.today(after)).isEqualTo(TODAY);
    assertThat(VnDays.start(TODAY)).isEqualTo(Instant.parse("2026-12-10T17:00:00Z"));
    assertThat(VnDays.historyStart(TODAY)).isEqualTo(VnDays.start(TODAY.minusDays(59)));
  }

  @Test
  void windows_cover_today_7_and_30_days_and_the_periods_before_without_overlap() {
    Map<LocalDate, Long> byDay = new HashMap<>();
    for (int i = 0; i < 60; i++) {
      byDay.put(TODAY.minusDays(i), 1L); // one per day for 60 days
    }
    byDay.put(TODAY, 5L);
    byDay.put(TODAY.minusDays(60), 1000L); // outside every window
    byDay.put(TODAY.plusDays(1), 1000L); // the future is ignored

    StatWindow w = new DailyCounts(9999, byDay).window(TODAY);

    assertThat(w).isEqualTo(new StatWindow(9999L, 5, 11, 34, 7, 30));
  }

  @Test
  void an_empty_history_gives_zeros_and_thirty_zero_points_oldest_first() {
    DailyCounts empty = DailyCounts.empty();

    assertThat(empty.window(TODAY)).isEqualTo(new StatWindow(0L, 0, 0, 0, 0, 0));
    assertThat(empty.windowWithoutTotal(TODAY).total()).isNull();
    List<SeriesPoint> series = empty.series(TODAY);
    assertThat(series).hasSize(30);
    assertThat(series.getFirst()).isEqualTo(new SeriesPoint(TODAY.minusDays(29), 0));
    assertThat(series.getLast()).isEqualTo(new SeriesPoint(TODAY, 0));
  }

  @Test
  void series_zero_fills_missing_days() {
    DailyCounts counts = new DailyCounts(3, Map.of(TODAY.minusDays(2), 3L));

    List<SeriesPoint> series = counts.series(TODAY);

    assertThat(series.get(27)).isEqualTo(new SeriesPoint(TODAY.minusDays(2), 3));
    assertThat(series.stream().mapToLong(SeriesPoint::value).sum()).isEqualTo(3);
  }
}
