package dev.platform.starter.stats;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A metric as read from the database: the all-time {@code total} and the values of the last {@link
 * VnDays#HISTORY_DAYS} Vietnam days (absent day = 0). Turns into {@link StatWindow}s and 30-day
 * series.
 */
public record DailyCounts(long total, Map<LocalDate, Long> byDay) {

  public DailyCounts {
    byDay = Map.copyOf(byDay);
  }

  public static DailyCounts empty() {
    return new DailyCounts(0, Map.of());
  }

  public StatWindow window(LocalDate today) {
    return windowOf(total, today);
  }

  /** For data with limited retention: no all-time total. */
  public StatWindow windowWithoutTotal(LocalDate today) {
    return windowOf(null, today);
  }

  private StatWindow windowOf(Long all, LocalDate today) {
    return new StatWindow(
        all,
        sum(today, 0, 1),
        sum(today, 0, 7),
        sum(today, 0, 30),
        sum(today, 7, 14),
        sum(today, 30, 60));
  }

  /** Days {@code today - fromAgo} back to {@code today - (toAgo - 1)}. */
  private long sum(LocalDate today, int fromAgo, int toAgo) {
    long n = 0;
    for (int ago = fromAgo; ago < toAgo; ago++) {
      n += byDay.getOrDefault(today.minusDays(ago), 0L);
    }
    return n;
  }

  /** Exactly {@link VnDays#SERIES_DAYS} points ending today, oldest first, zero-filled. */
  public List<SeriesPoint> series(LocalDate today) {
    List<SeriesPoint> points = new ArrayList<>(VnDays.SERIES_DAYS);
    for (int ago = VnDays.SERIES_DAYS - 1; ago >= 0; ago--) {
      LocalDate day = today.minusDays(ago);
      points.add(new SeriesPoint(day, byDay.getOrDefault(day, 0L)));
    }
    return List.copyOf(points);
  }
}
