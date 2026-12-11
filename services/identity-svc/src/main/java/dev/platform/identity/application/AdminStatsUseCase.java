package dev.platform.identity.application;

import dev.platform.identity.application.AdminStatsPort.Metric;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.SeriesPoint;
import dev.platform.starter.stats.StatWindow;
import dev.platform.starter.stats.VnDays;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The owner's read-only view of users: KPI windows, a paged account search and one account's
 * detail. Never returns password hashes, tokens or birth data; logs ids only.
 */
public class AdminStatsUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(AdminStatsUseCase.class);

  public static final int PAGE_SIZE = 20;
  public static final int MAX_Q = 100;
  public static final int MAX_PAGE = 10_000;
  public static final int LEDGER_ROWS = 50;
  public static final List<String> METHODS =
      List.of("google", "facebook", "password", "email_only");

  /** One account in a list: {@code methods} are google, facebook, password or email_only. */
  public record AccountSummary(
      UUID id,
      String email,
      String username,
      String displayName,
      List<String> methods,
      Instant createdAt,
      Instant lastSignInAt,
      long balance) {}

  public record PassRow(String kind, Instant startsAt, Instant endsAt, Integer questionsIncluded) {}

  public record AccountDetail(
      AccountSummary summary,
      List<LedgerEntryView> ledger,
      List<PassRow> passes,
      long profiles,
      long shares) {}

  public record AccountPage(List<AccountSummary> items, int page, boolean hasMore) {}

  public record Credits(
      StatWindow granted,
      StatWindow consumed,
      StatWindow reversed,
      long outstanding,
      long activePasses) {}

  public record Series(
      List<SeriesPoint> accounts, List<SeriesPoint> guests, List<SeriesPoint> signIns) {}

  public record Stats(
      StatWindow accounts,
      StatWindow guests,
      StatWindow signIns,
      Map<String, Long> accountsByMethod,
      Credits credits,
      StatWindow adminQuestions,
      StatWindow shares,
      long savedProfiles,
      Series series) {}

  private final AdminStatsPort port;
  private final Clock clock;

  public AdminStatsUseCase(AdminStatsPort port, Clock clock) {
    this.port = port;
    this.clock = clock;
  }

  public Stats stats(Site site) {
    LocalDate today = VnDays.today(clock);
    Instant since = VnDays.historyStart(today);
    Map<Metric, DailyCounts> m = new EnumMap<>(Metric.class);
    for (Metric metric : Metric.values()) {
      m.put(metric, port.daily(metric, site, since));
    }
    Map<String, Long> raw = port.accountsByMethod(site);
    Map<String, Long> byMethod = new LinkedHashMap<>();
    for (String method : METHODS) {
      byMethod.put(method, raw.getOrDefault(method, 0L));
    }
    return new Stats(
        m.get(Metric.ACCOUNTS).window(today),
        m.get(Metric.GUESTS).window(today),
        m.get(Metric.SIGN_INS).window(today),
        byMethod,
        new Credits(
            m.get(Metric.CREDITS_GRANTED).window(today),
            m.get(Metric.CREDITS_CONSUMED).window(today),
            m.get(Metric.CREDITS_REVERSED).window(today),
            port.outstandingCredits(site),
            port.activePasses(site, clock.instant())),
        m.get(Metric.ADMIN_QUESTIONS).window(today),
        m.get(Metric.SHARES).window(today),
        port.savedProfiles(site),
        new Series(
            m.get(Metric.ACCOUNTS).series(today),
            m.get(Metric.GUESTS).series(today),
            m.get(Metric.SIGN_INS).series(today)));
  }

  /** 20 accounts per 1-based page, newest first; {@code q} is trimmed, at most 100 chars. */
  public AccountPage accounts(Site site, String q, int page) {
    String text = q == null ? "" : q.strip();
    if (text.length() > MAX_Q) {
      throw new InvalidAdminRequestException("q", "at most " + MAX_Q + " characters");
    }
    if (page < 1 || page > MAX_PAGE) {
      throw new InvalidAdminRequestException("page", "must be 1 to " + MAX_PAGE);
    }
    UUID exact = uuid(text);
    List<AccountSummary> rows =
        port.findAccounts(
            site, text.isEmpty() ? null : text, exact, (page - 1) * PAGE_SIZE, PAGE_SIZE + 1);
    boolean more = rows.size() > PAGE_SIZE;
    return new AccountPage(more ? rows.subList(0, PAGE_SIZE) : rows, page, more);
  }

  /** One account of {@code site}; 404 when it is not there. */
  public AccountDetail account(Site site, UUID id) {
    AccountSummary summary = port.findAccount(site, id).orElseThrow(AccountNotFoundException::new);
    LOG.info("admin account view account_id={}", id);
    return new AccountDetail(
        summary, port.ledger(id, LEDGER_ROWS), port.passes(id), port.profiles(id), port.shares(id));
  }

  private static UUID uuid(String text) {
    if (text.length() != 36) {
      return null;
    }
    try {
      return UUID.fromString(text);
    } catch (IllegalArgumentException e) {
      return null; // catch-ok: free text that is not an id is a plain search
    }
  }
}
