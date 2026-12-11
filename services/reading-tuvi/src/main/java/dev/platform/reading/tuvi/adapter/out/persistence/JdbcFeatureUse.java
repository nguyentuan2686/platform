package dev.platform.reading.tuvi.adapter.out.persistence;

import dev.platform.reading.tuvi.application.usage.Feature;
import dev.platform.reading.tuvi.application.usage.FeatureUsePort;
import dev.platform.starter.stats.DailyCounts;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

/** {@code feature_use_day} (V10) on Postgres. */
public class JdbcFeatureUse implements FeatureUsePort {

  private final JdbcTemplate jdbc;

  public JdbcFeatureUse(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void increment(Feature feature, LocalDate day) {
    jdbc.update(
        "insert into feature_use_day (feature, day, count) values (?, ?, 1)"
            + " on conflict (feature, day) do update set count = feature_use_day.count + 1",
        feature.key(),
        day);
  }

  @Override
  public DailyCounts counts(Feature feature, LocalDate since) {
    Map<LocalDate, Long> byDay = new HashMap<>();
    jdbc.query(
        "select day, count from feature_use_day where feature = ? and day >= ?",
        (RowCallbackHandler)
            rs -> byDay.put(rs.getObject("day", LocalDate.class), rs.getLong("count")),
        feature.key(),
        since);
    Long total =
        jdbc.queryForObject(
            "select coalesce(sum(count), 0) from feature_use_day where feature = ?",
            Long.class,
            feature.key());
    return new DailyCounts(total == null ? 0 : total, byDay);
  }
}
