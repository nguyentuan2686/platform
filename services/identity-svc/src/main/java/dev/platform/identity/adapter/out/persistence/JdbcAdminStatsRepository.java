package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.AdminStatsPort;
import dev.platform.identity.application.AdminStatsUseCase.AccountSummary;
import dev.platform.identity.application.AdminStatsUseCase.PassRow;
import dev.platform.identity.application.LedgerEntryView;
import dev.platform.identity.domain.CreditSource;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The owner's read-only aggregates over account, guest, session, credit_ledger, pass, admin_use,
 * chart_profile and profile_share. Tables without a site column are scoped by joining account (or
 * guest). Days are Vietnam days; no password hash, token or birth column is ever selected.
 */
public class JdbcAdminStatsRepository implements AdminStatsPort {

  /** A metric as {@code from ... where ...} (binds {@code :site}), its value and its timestamp. */
  private record Query(String fromWhere, String value, String ts) {}

  private static final String LEDGER_OF_SITE =
      "from credit_ledger l join account a on a.id = l.account_id where a.site = :site";

  private static final String PROFILE_SITE =
      " left join account pa on pa.id = p.account_id left join guest pg on pg.id = p.guest_id";

  private static final Map<Metric, Query> QUERIES =
      Map.of(
          Metric.ACCOUNTS,
          new Query("from account a where a.site = :site", "count(*)", "a.created_at"),
          Metric.GUESTS,
          new Query("from guest g where g.site = :site", "count(*)", "g.created_at"),
          Metric.SIGN_INS,
          new Query(
              "from session s where s.site = :site and s.account_id is not null",
              "count(*)",
              "s.created_at"),
          Metric.CREDITS_GRANTED,
          new Query(
              LEDGER_OF_SITE + " and l.delta > 0 and l.reason in ('purchase', 'signup_bonus')",
              "coalesce(sum(l.delta), 0)",
              "l.created_at"),
          Metric.CREDITS_CONSUMED,
          new Query(
              LEDGER_OF_SITE + " and l.source = 'CREDIT' and l.reason in ('consume', 'refund')",
              "-coalesce(sum(l.delta), 0)",
              "l.created_at"),
          Metric.CREDITS_REVERSED,
          new Query(
              LEDGER_OF_SITE + " and l.reason = 'reversal'",
              "-coalesce(sum(l.delta), 0)",
              "l.created_at"),
          Metric.ADMIN_QUESTIONS,
          new Query(
              "from admin_use u join account a on a.id = u.account_id"
                  + " where a.site = :site and u.refunded_at is null",
              "count(*)",
              "u.created_at"),
          Metric.SHARES,
          new Query(
              "from profile_share s join chart_profile p on p.id = s.profile_id"
                  + PROFILE_SITE
                  + " where coalesce(pa.site, pg.site) = :site",
              "count(*)",
              "s.created_at"));

  private static final String SUMMARY_SELECT =
      "select a.id, a.email, c.username, a.display_name, a.created_at,"
          + " (select max(s.created_at) from session s where s.account_id = a.id)"
          + " as last_sign_in_at,"
          + " (select coalesce(sum(l.delta), 0) from credit_ledger l"
          + " where l.account_id = a.id and l.source = 'CREDIT') as balance,"
          + " array(select i.provider from account_identity i where i.account_id = a.id"
          + " order by i.provider) as providers,"
          + " (c.account_id is not null) as has_password"
          + " from account a left join account_credential c on c.account_id = a.id"
          + " where a.site = :site";

  private final JdbcClient jdbc;

  public JdbcAdminStatsRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public DailyCounts daily(Metric metric, Site site, Instant since) {
    Query q = QUERIES.get(metric);
    Map<LocalDate, Long> byDay = new HashMap<>();
    jdbc.sql(
            "select ("
                + q.ts()
                + " at time zone 'Asia/Ho_Chi_Minh')::date as day, "
                + q.value()
                + " as n "
                + q.fromWhere()
                + " and "
                + q.ts()
                + " >= :since group by 1")
        .param("site", site.key())
        .param("since", Timestamps.toDb(since))
        .query(
            (RowCallbackHandler)
                rs -> byDay.put(rs.getObject("day", LocalDate.class), rs.getLong("n")));
    long total =
        jdbc.sql("select " + q.value() + " " + q.fromWhere())
            .param("site", site.key())
            .query(Long.class)
            .single();
    return new DailyCounts(total, byDay);
  }

  @Override
  public Map<String, Long> accountsByMethod(Site site) {
    String google =
        "exists (select 1 from account_identity i where i.account_id = a.id"
            + " and i.provider = 'google')";
    String facebook =
        "exists (select 1 from account_identity i where i.account_id = a.id"
            + " and i.provider = 'facebook')";
    String identity = "exists (select 1 from account_identity i where i.account_id = a.id)";
    String password = "exists (select 1 from account_credential c where c.account_id = a.id)";
    Map<String, Long> out = new HashMap<>();
    jdbc.sql(
            "select count(*) filter (where "
                + google
                + ") as google, count(*) filter (where "
                + facebook
                + ") as facebook, count(*) filter (where "
                + password
                + ") as password, count(*) filter (where not "
                + identity
                + " and not "
                + password
                + ") as email_only from account a where a.site = :site")
        .param("site", site.key())
        .query(
            (RowCallbackHandler)
                rs -> {
                  for (String m : List.of("google", "facebook", "password", "email_only")) {
                    out.put(m, rs.getLong(m));
                  }
                });
    return out;
  }

  @Override
  public long outstandingCredits(Site site) {
    return jdbc.sql(
            "select coalesce(sum(l.delta), 0) " + LEDGER_OF_SITE + " and l.source = 'CREDIT'")
        .param("site", site.key())
        .query(Long.class)
        .single();
  }

  @Override
  public long activePasses(Site site, Instant now) {
    return jdbc.sql(
            "select count(*) from pass p join account a on a.id = p.account_id"
                + " where a.site = :site and p.starts_at <= :now and p.ends_at > :now")
        .param("site", site.key())
        .param("now", Timestamps.toDb(now))
        .query(Long.class)
        .single();
  }

  @Override
  public long savedProfiles(Site site) {
    return jdbc.sql(
            "select count(*) from chart_profile p"
                + PROFILE_SITE
                + " where coalesce(pa.site, pg.site) = :site")
        .param("site", site.key())
        .query(Long.class)
        .single();
  }

  @Override
  public List<AccountSummary> findAccounts(
      Site site, String like, UUID exactId, int offset, int limit) {
    StringBuilder sql = new StringBuilder(SUMMARY_SELECT);
    if (like != null) {
      sql.append(
          " and (a.email ilike :like escape '\\' or c.pending_email ilike :like escape '\\'"
              + " or c.username::text ilike :like escape '\\'"
              + " or a.display_name ilike :like escape '\\'");
      if (exactId != null) {
        sql.append(" or a.id = :id");
      }
      sql.append(")");
    }
    sql.append(" order by a.created_at desc, a.id desc limit :limit offset :offset");
    JdbcClient.StatementSpec spec =
        jdbc.sql(sql.toString())
            .param("site", site.key())
            .param("limit", limit)
            .param("offset", offset);
    if (like != null) {
      spec = spec.param("like", "%" + escapeLike(like) + "%");
      if (exactId != null) {
        spec = spec.param("id", exactId);
      }
    }
    return spec.query(JdbcAdminStatsRepository::summary).list();
  }

  /** {@code %}, {@code _} and the escape character itself match literally. */
  static String escapeLike(String s) {
    return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }

  @Override
  public Optional<AccountSummary> findAccount(Site site, UUID id) {
    return jdbc.sql(SUMMARY_SELECT + " and a.id = :id")
        .param("site", site.key())
        .param("id", id)
        .query(JdbcAdminStatsRepository::summary)
        .optional();
  }

  private static AccountSummary summary(ResultSet rs, int n) throws SQLException {
    List<String> methods = new ArrayList<>();
    Array providers = rs.getArray("providers");
    if (providers != null) {
      for (Object p : (Object[]) providers.getArray()) {
        methods.add(String.valueOf(p));
      }
    }
    if (rs.getBoolean("has_password")) {
      methods.add("password");
    }
    if (methods.isEmpty()) {
      methods.add("email_only");
    }
    return new AccountSummary(
        rs.getObject("id", UUID.class),
        rs.getString("email"),
        rs.getString("username"),
        rs.getString("display_name"),
        List.copyOf(methods),
        Timestamps.read(rs, "created_at"),
        Timestamps.readNullable(rs, "last_sign_in_at"),
        rs.getLong("balance"));
  }

  @Override
  public List<LedgerEntryView> ledger(UUID accountId, int limit) {
    return jdbc.sql(
            "select delta, source, reason, topic, created_at from credit_ledger"
                + " where account_id = :id order by id desc limit :limit")
        .param("id", accountId)
        .param("limit", limit)
        .query(
            (rs, n) ->
                new LedgerEntryView(
                    rs.getInt("delta"),
                    CreditSource.valueOf(rs.getString("source")),
                    rs.getString("reason"),
                    rs.getString("topic"),
                    Timestamps.read(rs, "created_at")))
        .list();
  }

  @Override
  public List<PassRow> passes(UUID accountId) {
    return jdbc.sql(
            "select kind, starts_at, ends_at, questions_included from pass"
                + " where account_id = :id order by starts_at desc")
        .param("id", accountId)
        .query(
            (rs, n) ->
                new PassRow(
                    rs.getString("kind"),
                    Timestamps.read(rs, "starts_at"),
                    Timestamps.read(rs, "ends_at"),
                    (Integer) rs.getObject("questions_included")))
        .list();
  }

  @Override
  public long profiles(UUID accountId) {
    return jdbc.sql("select count(*) from chart_profile where account_id = :id")
        .param("id", accountId)
        .query(Long.class)
        .single();
  }

  @Override
  public long shares(UUID accountId) {
    return jdbc.sql(
            "select count(*) from profile_share s join chart_profile p on p.id = s.profile_id"
                + " where p.account_id = :id")
        .param("id", accountId)
        .query(Long.class)
        .single();
  }
}
