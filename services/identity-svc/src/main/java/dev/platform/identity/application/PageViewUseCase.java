package dev.platform.identity.application;

import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.SeriesPoint;
import dev.platform.starter.stats.StatWindow;
import dev.platform.starter.stats.VnDays;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Page views counted by the site itself: web aggregates beacons and flushes batches here (no raw
 * IP, no user agent: only a normalised path, a referrer source name, a device class and a daily
 * HMAC visitor hash). Read back as traffic statistics for the admin; old rows are purged.
 */
public class PageViewUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(PageViewUseCase.class);

  public static final int MAX_VIEW_ROWS = 500;
  public static final int MAX_VISITOR_ROWS = 5000;
  public static final int MAX_PATH = 200;
  public static final int MAX_REFERRER = 60;
  public static final int MAX_COUNT = 100_000;
  public static final int TOP = 15;
  public static final int VISITOR_RETENTION_DAYS = 35;
  public static final int VIEW_RETENTION_DAYS = 400;
  public static final List<String> DEVICES = List.of("mobile", "tablet", "desktop");

  private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
  private static final Comparator<PageViewRow> VIEW_ORDER =
      Comparator.comparing(PageViewRow::day)
          .thenComparing(PageViewRow::path)
          .thenComparing(PageViewRow::referrer)
          .thenComparing(PageViewRow::device);
  private static final Comparator<VisitorRow> VISITOR_ORDER =
      Comparator.comparing(VisitorRow::day).thenComparing(VisitorRow::hash);
  private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}\\s]");

  /** One counter increment: {@code count} views of {@code path} on {@code day}. */
  public record PageViewRow(
      LocalDate day, String path, String referrer, String device, int count) {}

  /** One visitor seen on {@code day}: a 64-hex HMAC that changes every day. */
  public record VisitorRow(LocalDate day, String hash) {}

  /** A top-list row: a path or a referrer and its views. */
  public record Ranked(String key, long views) {}

  /** The traffic page. Visitors have no total: their rows are kept 35 days only. */
  public record Traffic(
      StatWindow views,
      StatWindow visitors,
      List<SeriesPoint> viewSeries,
      List<SeriesPoint> visitorSeries,
      List<Ranked> topPages,
      List<Ranked> referrers,
      Map<String, Long> devices) {}

  private final PageViewPort port;
  private final Clock clock;
  private final TransactionOperations tx;

  public PageViewUseCase(PageViewPort port, Clock clock, TransactionOperations tx) {
    this.port = port;
    this.clock = clock;
    this.tx = tx;
  }

  /** Validates the whole batch first (400 on the first broken rule), then stores it. */
  public void record(Site site, List<PageViewRow> views, List<VisitorRow> visitors) {
    List<PageViewRow> v = views == null ? List.of() : views;
    List<VisitorRow> h = visitors == null ? List.of() : visitors;
    if (v.size() > MAX_VIEW_ROWS) {
      throw new InvalidAdminRequestException("views", "at most " + MAX_VIEW_ROWS + " rows");
    }
    if (h.size() > MAX_VISITOR_ROWS) {
      throw new InvalidAdminRequestException("visitors", "at most " + MAX_VISITOR_ROWS + " rows");
    }
    LocalDate today = VnDays.today(clock);
    Map<PageViewRow, Integer> merged = new LinkedHashMap<>();
    for (PageViewRow row : v) {
      validate(row, today);
      merged.merge(
          new PageViewRow(row.day(), row.path(), row.referrer(), row.device(), 0),
          row.count(),
          Integer::sum);
    }
    Set<VisitorRow> unique = new LinkedHashSet<>();
    for (VisitorRow row : h) {
      day(row.day(), today, "visitors.day");
      if (row.hash() == null || !HASH.matcher(row.hash()).matches()) {
        throw new InvalidAdminRequestException("visitors.hash", "must be 64 lowercase hex");
      }
      unique.add(row);
    }
    List<PageViewRow> rows = new ArrayList<>(merged.size());
    merged.forEach(
        (k, count) ->
            rows.add(new PageViewRow(k.day(), k.path(), k.referrer(), k.device(), count)));
    // A fixed key order: two concurrent flushes lock their rows in the same order (no deadlock).
    rows.sort(VIEW_ORDER);
    List<VisitorRow> hashes = new ArrayList<>(unique);
    hashes.sort(VISITOR_ORDER);
    tx.executeWithoutResult(
        status -> {
          if (!rows.isEmpty()) {
            port.addViews(site, rows);
          }
          if (!hashes.isEmpty()) {
            port.addVisitors(site, hashes);
          }
        });
    LOG.info(
        "page views recorded site={} view_rows={} visitor_rows={}",
        site.key(),
        rows.size(),
        unique.size());
  }

  private static void validate(PageViewRow row, LocalDate today) {
    day(row.day(), today, "views.day");
    String path = row.path();
    if (path == null
        || !path.startsWith("/")
        || path.length() > MAX_PATH
        || CONTROL.matcher(path).find()) {
      throw new InvalidAdminRequestException(
          "views.path", "must start with / and have at most " + MAX_PATH + " characters");
    }
    String ref = row.referrer();
    if (ref == null || ref.isEmpty() || ref.length() > MAX_REFERRER || hasControl(ref)) {
      throw new InvalidAdminRequestException(
          "views.referrer", "must have 1 to " + MAX_REFERRER + " characters");
    }
    if (!DEVICES.contains(row.device())) {
      throw new InvalidAdminRequestException("views.device", "must be mobile, tablet or desktop");
    }
    if (row.count() < 1 || row.count() > MAX_COUNT) {
      throw new InvalidAdminRequestException("views.count", "must be 1 to " + MAX_COUNT);
    }
  }

  private static boolean hasControl(String s) {
    return s.chars().anyMatch(Character::isISOControl);
  }

  private static void day(LocalDate day, LocalDate today, String field) {
    if (day == null || day.isBefore(today.minusDays(2)) || day.isAfter(today.plusDays(1))) {
      throw new InvalidAdminRequestException(field, "must be within today-2 and today+1");
    }
  }

  public Traffic traffic(Site site) {
    LocalDate today = VnDays.today(clock);
    LocalDate history = today.minusDays(VnDays.HISTORY_DAYS - 1L);
    LocalDate d30 = VnDays.d30Start(today);
    DailyCounts views = port.views(site, history);
    DailyCounts visitors = port.visitors(site, history);
    Map<String, Long> byDevice = port.devices(site, d30);
    Map<String, Long> devices = new LinkedHashMap<>();
    for (String d : DEVICES) {
      devices.put(d, byDevice.getOrDefault(d, 0L));
    }
    return new Traffic(
        views.window(today),
        visitors.windowWithoutTotal(today),
        views.series(today),
        visitors.series(today),
        port.top(site, PageViewPort.Dimension.PATH, d30, TOP),
        port.top(site, PageViewPort.Dimension.REFERRER, d30, TOP),
        devices);
  }

  /** Deletes visitor hashes older than 35 days and view counters older than 400 days. */
  public void purge() {
    LocalDate today = VnDays.today(clock);
    int visitors = port.deleteVisitorsBefore(today.minusDays(VISITOR_RETENTION_DAYS));
    int views = port.deleteViewsBefore(today.minusDays(VIEW_RETENTION_DAYS));
    LOG.info("page view retention: visitor_rows={} view_rows={}", visitors, views);
  }
}
