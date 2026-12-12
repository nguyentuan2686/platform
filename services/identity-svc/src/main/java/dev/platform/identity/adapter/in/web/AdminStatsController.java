package dev.platform.identity.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.identity.application.AccountNotFoundException;
import dev.platform.identity.application.AdminStatsUseCase;
import dev.platform.identity.application.AdminStatsUseCase.AccountSummary;
import dev.platform.identity.application.InvalidAdminRequestException;
import dev.platform.identity.application.PageViewUseCase;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.SeriesPoint;
import dev.platform.starter.stats.StatWindow;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The owner's read-only user and traffic statistics for the web admin console. Needs {@code
 * X-Internal-Token} (platform filter) and {@code X-Admin-Token} ({@link AdminTokenFilter}). The
 * site comes from the {@code site} query parameter ({@code tuvi} by default).
 */
@RestController
public class AdminStatsController {

  private final AdminStatsUseCase stats;
  private final PageViewUseCase pageViews;

  public AdminStatsController(AdminStatsUseCase stats, PageViewUseCase pageViews) {
    this.stats = stats;
    this.pageViews = pageViews;
  }

  public record CreditsBody(
      StatWindow granted,
      StatWindow consumed,
      StatWindow reversed,
      long outstanding,
      @JsonProperty("active_passes") long activePasses) {}

  public record SeriesBody(
      List<SeriesPoint> accounts,
      List<SeriesPoint> guests,
      @JsonProperty("sign_ins") List<SeriesPoint> signIns) {}

  public record StatsBody(
      StatWindow accounts,
      StatWindow guests,
      @JsonProperty("sign_ins") StatWindow signIns,
      @JsonProperty("accounts_by_method") Map<String, Long> accountsByMethod,
      CreditsBody credits,
      @JsonProperty("admin_questions") StatWindow adminQuestions,
      StatWindow shares,
      @JsonProperty("saved_profiles") long savedProfiles,
      SeriesBody series) {

    static StatsBody from(AdminStatsUseCase.Stats s) {
      return new StatsBody(
          s.accounts(),
          s.guests(),
          s.signIns(),
          s.accountsByMethod(),
          new CreditsBody(
              s.credits().granted(),
              s.credits().consumed(),
              s.credits().reversed(),
              s.credits().outstanding(),
              s.credits().activePasses()),
          s.adminQuestions(),
          s.shares(),
          s.savedProfiles(),
          new SeriesBody(s.series().accounts(), s.series().guests(), s.series().signIns()));
    }
  }

  public record AccountBody(
      UUID id,
      String email,
      String username,
      @JsonProperty("display_name") String displayName,
      List<String> methods,
      @JsonProperty("created_at") Instant createdAt,
      @JsonProperty("last_sign_in_at") Instant lastSignInAt,
      long balance) {

    static AccountBody from(AccountSummary a) {
      return new AccountBody(
          a.id(),
          a.email(),
          a.username(),
          a.displayName(),
          a.methods(),
          a.createdAt(),
          a.lastSignInAt(),
          a.balance());
    }
  }

  public record AccountListBody(
      List<AccountBody> items, int page, @JsonProperty("has_more") boolean hasMore) {}

  public record LedgerBody(
      int delta,
      String source,
      String reason,
      String topic,
      @JsonProperty("created_at") Instant createdAt) {}

  public record PassBody(
      String kind,
      @JsonProperty("starts_at") Instant startsAt,
      @JsonProperty("ends_at") Instant endsAt,
      @JsonProperty("questions_included") Integer questionsIncluded) {}

  public record AccountDetailBody(
      UUID id,
      String email,
      String username,
      @JsonProperty("display_name") String displayName,
      List<String> methods,
      @JsonProperty("created_at") Instant createdAt,
      @JsonProperty("last_sign_in_at") Instant lastSignInAt,
      long balance,
      List<LedgerBody> ledger,
      List<PassBody> passes,
      long profiles,
      long shares) {}

  public record RankedPath(String path, long views) {}

  public record RankedReferrer(String referrer, long views) {}

  public record TrafficSeries(List<SeriesPoint> views, List<SeriesPoint> visitors) {}

  public record TrafficBody(
      StatWindow views,
      StatWindow visitors,
      TrafficSeries series,
      @JsonProperty("top_pages_d30") List<RankedPath> topPages,
      @JsonProperty("referrers_d30") List<RankedReferrer> referrers,
      @JsonProperty("devices_d30") Map<String, Long> devices) {}

  @GetMapping("/admin/stats")
  StatsBody stats(@RequestParam(value = "site", required = false) String site) {
    return StatsBody.from(stats.stats(site(site)));
  }

  @GetMapping("/admin/accounts")
  AccountListBody accounts(
      @RequestParam(value = "site", required = false) String site,
      @RequestParam(value = "q", required = false) String q,
      @RequestParam(value = "page", required = false) String page) {
    AdminStatsUseCase.AccountPage result = stats.accounts(site(site), q, page(page));
    return new AccountListBody(
        result.items().stream().map(AccountBody::from).toList(), result.page(), result.hasMore());
  }

  @GetMapping("/admin/accounts/{id}")
  AccountDetailBody account(
      @RequestParam(value = "site", required = false) String site, @PathVariable("id") String id) {
    AdminStatsUseCase.AccountDetail d = stats.account(site(site), accountId(id));
    AccountSummary a = d.summary();
    return new AccountDetailBody(
        a.id(),
        a.email(),
        a.username(),
        a.displayName(),
        a.methods(),
        a.createdAt(),
        a.lastSignInAt(),
        a.balance(),
        d.ledger().stream()
            .map(
                l ->
                    new LedgerBody(
                        l.delta(), l.source().name(), l.reason(), l.topic(), l.createdAt()))
            .toList(),
        d.passes().stream()
            .map(p -> new PassBody(p.kind(), p.startsAt(), p.endsAt(), p.questionsIncluded()))
            .toList(),
        d.profiles(),
        d.shares());
  }

  @GetMapping("/admin/traffic")
  TrafficBody traffic(@RequestParam(value = "site", required = false) String site) {
    PageViewUseCase.Traffic t = pageViews.traffic(site(site));
    return new TrafficBody(
        t.views(),
        t.visitors(),
        new TrafficSeries(t.viewSeries(), t.visitorSeries()),
        t.topPages().stream().map(r -> new RankedPath(r.key(), r.views())).toList(),
        t.referrers().stream().map(r -> new RankedReferrer(r.key(), r.views())).toList(),
        t.devices());
  }

  /**
   * {@code tuvi} (also when absent), {@code astro} or {@code find}; anything else is a 400 on
   * {@code site}.
   */
  static Site site(String raw) {
    if (raw == null || raw.isEmpty()) {
      return Site.TUVI;
    }
    return Site.parse(raw)
        .orElseThrow(() -> new InvalidAdminRequestException("site", "must be tuvi, astro or find"));
  }

  private static int page(String raw) {
    if (raw == null || raw.isEmpty()) {
      return 1;
    }
    if (!raw.matches("\\d{1,5}")) {
      throw new InvalidAdminRequestException("page", "must be a positive number");
    }
    return Integer.parseInt(raw);
  }

  /** A malformed id cannot name an account: 404, as for an unknown one. */
  private static UUID accountId(String raw) {
    try {
      return UUID.fromString(raw);
    } catch (IllegalArgumentException e) {
      throw new AccountNotFoundException();
    }
  }
}
