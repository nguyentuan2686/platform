package dev.platform.identity.application;

import dev.platform.identity.application.PageViewUseCase.PageViewRow;
import dev.platform.identity.application.PageViewUseCase.Ranked;
import dev.platform.identity.application.PageViewUseCase.VisitorRow;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** {@code page_view_day} and {@code visitor_day}: the site's own page-view counts. */
public interface PageViewPort {

  /** A column the top lists group by. */
  enum Dimension {
    PATH,
    REFERRER
  }

  /** Adds each row's count to its (site, day, path, referrer, device) counter. */
  void addViews(Site site, List<PageViewRow> rows);

  /** Inserts each (site, day, hash) once; repeats are ignored. */
  void addVisitors(Site site, List<VisitorRow> rows);

  /** Views per day since {@code since} and the all-time total. */
  DailyCounts views(Site site, LocalDate since);

  /** Distinct visitors per day since {@code since} (a visitor on two days counts twice). */
  DailyCounts visitors(Site site, LocalDate since);

  /** The most viewed paths or referrers since {@code since}, most views first. */
  List<Ranked> top(Site site, Dimension dimension, LocalDate since, int limit);

  /** Views by device since {@code since}; absent device = 0. */
  Map<String, Long> devices(Site site, LocalDate since);

  int deleteVisitorsBefore(LocalDate day);

  int deleteViewsBefore(LocalDate day);
}
