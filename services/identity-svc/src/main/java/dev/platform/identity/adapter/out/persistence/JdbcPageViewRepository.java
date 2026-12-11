package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.PageViewPort;
import dev.platform.identity.application.PageViewUseCase.PageViewRow;
import dev.platform.identity.application.PageViewUseCase.Ranked;
import dev.platform.identity.application.PageViewUseCase.VisitorRow;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

/** {@code page_view_day} and {@code visitor_day} (V11); joins the caller's transaction. */
public class JdbcPageViewRepository implements PageViewPort {

  private final JdbcTemplate jdbc;

  public JdbcPageViewRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void addViews(Site site, List<PageViewRow> rows) {
    jdbc.batchUpdate(
        "insert into page_view_day (site, day, path, referrer, device, views)"
            + " values (?, ?, ?, ?, ?, ?) on conflict (site, day, path, referrer, device)"
            + " do update set views = page_view_day.views + excluded.views",
        rows,
        rows.size(),
        (ps, r) -> {
          ps.setString(1, site.key());
          ps.setObject(2, r.day());
          ps.setString(3, r.path());
          ps.setString(4, r.referrer());
          ps.setString(5, r.device());
          ps.setLong(6, r.count());
        });
  }

  @Override
  public void addVisitors(Site site, List<VisitorRow> rows) {
    jdbc.batchUpdate(
        "insert into visitor_day (site, day, hash) values (?, ?, ?) on conflict do nothing",
        rows,
        rows.size(),
        (ps, r) -> {
          ps.setString(1, site.key());
          ps.setObject(2, r.day());
          ps.setString(3, r.hash());
        });
  }

  @Override
  public DailyCounts views(Site site, LocalDate since) {
    Map<LocalDate, Long> byDay = new HashMap<>();
    jdbc.query(
        "select day, sum(views) as n from page_view_day where site = ? and day >= ? group by day",
        (RowCallbackHandler) rs -> byDay.put(rs.getObject("day", LocalDate.class), rs.getLong("n")),
        site.key(),
        since);
    Long total =
        jdbc.queryForObject(
            "select coalesce(sum(views), 0) from page_view_day where site = ?",
            Long.class,
            site.key());
    return new DailyCounts(total == null ? 0 : total, byDay);
  }

  @Override
  public DailyCounts visitors(Site site, LocalDate since) {
    Map<LocalDate, Long> byDay = new HashMap<>();
    jdbc.query(
        "select day, count(*) as n from visitor_day where site = ? and day >= ? group by day",
        (RowCallbackHandler) rs -> byDay.put(rs.getObject("day", LocalDate.class), rs.getLong("n")),
        site.key(),
        since);
    return new DailyCounts(0, byDay);
  }

  @Override
  public List<Ranked> top(Site site, Dimension dimension, LocalDate since, int limit) {
    String column = dimension == Dimension.PATH ? "path" : "referrer";
    return jdbc.query(
        "select "
            + column
            + " as k, sum(views) as n from page_view_day where site = ? and day >= ?"
            + " group by 1 order by 2 desc, 1 limit ?",
        (rs, n) -> new Ranked(rs.getString("k"), rs.getLong("n")),
        site.key(),
        since,
        limit);
  }

  @Override
  public Map<String, Long> devices(Site site, LocalDate since) {
    Map<String, Long> out = new HashMap<>();
    jdbc.query(
        "select device, sum(views) as n from page_view_day where site = ? and day >= ?"
            + " group by device",
        (RowCallbackHandler) rs -> out.put(rs.getString("device"), rs.getLong("n")),
        site.key(),
        since);
    return out;
  }

  @Override
  public int deleteVisitorsBefore(LocalDate day) {
    return jdbc.update("delete from visitor_day where day < ?", day);
  }

  @Override
  public int deleteViewsBefore(LocalDate day) {
    return jdbc.update("delete from page_view_day where day < ?", day);
  }
}
