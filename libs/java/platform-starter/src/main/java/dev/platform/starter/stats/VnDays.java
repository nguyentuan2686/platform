package dev.platform.starter.stats;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Vietnam calendar days ({@code Asia/Ho_Chi_Minh}), the day boundary of every admin statistic. */
public final class VnDays {

  public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

  /** Days of history a {@link StatWindow} needs: 30 days and the 30 before them. */
  public static final int HISTORY_DAYS = 60;

  /** Days in a daily series. */
  public static final int SERIES_DAYS = 30;

  private VnDays() {}

  /** Today in Vietnam. */
  public static LocalDate today(Clock clock) {
    return LocalDate.ofInstant(clock.instant(), ZONE);
  }

  /** 00:00 Vietnam time of {@code day}. */
  public static Instant start(LocalDate day) {
    return day.atStartOfDay(ZONE).toInstant();
  }

  /** The start of the oldest day a {@link StatWindow} for {@code today} reads. */
  public static Instant historyStart(LocalDate today) {
    return start(today.minusDays(HISTORY_DAYS - 1L));
  }

  /** The first day of the 30-day window ending {@code today}. */
  public static LocalDate d30Start(LocalDate today) {
    return today.minusDays(SERIES_DAYS - 1L);
  }
}
