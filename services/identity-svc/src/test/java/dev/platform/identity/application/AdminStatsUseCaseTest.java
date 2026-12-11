package dev.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.application.AdminStatsPort.Metric;
import dev.platform.identity.application.AdminStatsUseCase.AccountSummary;
import dev.platform.identity.application.AdminStatsUseCase.PassRow;
import dev.platform.identity.domain.CreditSource;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.stats.StatWindow;
import dev.platform.starter.stats.VnDays;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AdminStatsUseCaseTest {

  static final Instant NOW = Instant.parse("2026-12-11T01:00:00Z");
  static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

  final FakePort port = new FakePort();
  final AdminStatsUseCase useCase = new AdminStatsUseCase(port, CLOCK);

  static AccountSummary summary(int i) {
    return new AccountSummary(
        UUID.randomUUID(), "a" + i + "@x.vn", null, null, List.of("email_only"), NOW, null, 0);
  }

  @Test
  void stats_reads_every_metric_from_the_vn_history_start_and_fills_every_method() {
    port.counts = Map.of(Metric.ACCOUNTS, new DailyCounts(10, Map.of(TODAY, 2L)));

    AdminStatsUseCase.Stats stats = useCase.stats(Site.TUVI);

    assertThat(port.since).isEqualTo(VnDays.historyStart(TODAY));
    assertThat(stats.accounts()).isEqualTo(new StatWindow(10L, 2, 2, 2, 0, 0));
    assertThat(stats.guests()).isEqualTo(new StatWindow(0L, 0, 0, 0, 0, 0));
    assertThat(stats.accountsByMethod())
        .containsExactly(
            Map.entry("google", 3L),
            Map.entry("facebook", 0L),
            Map.entry("password", 0L),
            Map.entry("email_only", 0L));
    assertThat(stats.credits().outstanding()).isEqualTo(42);
    assertThat(stats.credits().activePasses()).isEqualTo(1);
    assertThat(port.passesAt).isEqualTo(NOW);
    assertThat(stats.savedProfiles()).isEqualTo(5);
    assertThat(stats.series().accounts()).hasSize(30);
    assertThat(stats.series().accounts().getLast().value()).isEqualTo(2);
    assertThat(stats.series().signIns()).hasSize(30);
  }

  @Test
  void accounts_pages_by_20_and_reports_more() {
    IntStream.range(0, 25).forEach(i -> port.accounts.add(summary(i)));

    AdminStatsUseCase.AccountPage first = useCase.accounts(Site.TUVI, "  ", 1);
    AdminStatsUseCase.AccountPage second = useCase.accounts(Site.TUVI, null, 2);

    assertThat(first.items()).hasSize(20);
    assertThat(first.hasMore()).isTrue();
    assertThat(port.like).isNull();
    assertThat(second.items()).hasSize(5);
    assertThat(second.hasMore()).isFalse();
    assertThat(second.page()).isEqualTo(2);
  }

  @Test
  void q_is_trimmed_and_an_id_is_also_matched_exactly() {
    UUID id = UUID.randomUUID();

    useCase.accounts(Site.TUVI, "  Tuan ", 1);
    assertThat(port.like).isEqualTo("Tuan");
    assertThat(port.exactId).isNull();

    useCase.accounts(Site.TUVI, id.toString(), 1);
    assertThat(port.exactId).isEqualTo(id);
    assertThat(port.like).isEqualTo(id.toString());
  }

  @Test
  void q_over_100_chars_and_a_bad_page_are_400() {
    assertThatThrownBy(() -> useCase.accounts(Site.TUVI, "x".repeat(101), 1))
        .isInstanceOfSatisfying(
            InvalidAdminRequestException.class, e -> assertThat(e.field()).isEqualTo("q"));
    assertThatThrownBy(() -> useCase.accounts(Site.TUVI, null, 0))
        .isInstanceOfSatisfying(
            InvalidAdminRequestException.class, e -> assertThat(e.field()).isEqualTo("page"));
    useCase.accounts(Site.TUVI, "x".repeat(100), 1);
  }

  @Test
  void account_detail_has_ledger_passes_and_counts_and_404s_off_site() {
    AccountSummary s = summary(1);
    port.accounts.add(s);

    AdminStatsUseCase.AccountDetail detail = useCase.account(Site.TUVI, s.id());

    assertThat(detail.summary()).isEqualTo(s);
    assertThat(detail.ledger()).hasSize(1);
    assertThat(port.ledgerLimit).isEqualTo(50);
    assertThat(detail.passes()).hasSize(1);
    assertThat(detail.profiles()).isEqualTo(1);
    assertThat(detail.shares()).isEqualTo(2);
    assertThatThrownBy(() -> useCase.account(Site.ASTRO, s.id()))
        .isInstanceOf(AccountNotFoundException.class);
  }

  static final class FakePort implements AdminStatsPort {
    Map<Metric, DailyCounts> counts = Map.of();
    final List<AccountSummary> accounts = new ArrayList<>();
    Instant since;
    Instant passesAt;
    String like;
    UUID exactId;
    int ledgerLimit;

    @Override
    public DailyCounts daily(Metric metric, Site site, Instant since) {
      this.since = since;
      return counts.getOrDefault(metric, DailyCounts.empty());
    }

    @Override
    public Map<String, Long> accountsByMethod(Site site) {
      return Map.of("google", 3L);
    }

    @Override
    public long outstandingCredits(Site site) {
      return 42;
    }

    @Override
    public long activePasses(Site site, Instant now) {
      passesAt = now;
      return 1;
    }

    @Override
    public long savedProfiles(Site site) {
      return 5;
    }

    @Override
    public List<AccountSummary> findAccounts(
        Site site, String like, UUID exactId, int offset, int limit) {
      this.like = like;
      this.exactId = exactId;
      return accounts.subList(
          Math.min(offset, accounts.size()), Math.min(offset + limit, accounts.size()));
    }

    @Override
    public Optional<AccountSummary> findAccount(Site site, UUID id) {
      return site == Site.TUVI
          ? accounts.stream().filter(a -> a.id().equals(id)).findFirst()
          : Optional.empty();
    }

    @Override
    public List<LedgerEntryView> ledger(UUID accountId, int limit) {
      ledgerLimit = limit;
      return List.of(new LedgerEntryView(1, CreditSource.CREDIT, "signup_bonus", null, NOW));
    }

    @Override
    public List<PassRow> passes(UUID accountId) {
      return List.of(new PassRow("MONTH", NOW, NOW.plusSeconds(60), null));
    }

    @Override
    public long profiles(UUID accountId) {
      return 1;
    }

    @Override
    public long shares(UUID accountId) {
      return 2;
    }
  }
}
