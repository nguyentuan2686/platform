package dev.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.platform.identity.domain.AdminPolicy;
import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.CreditSource;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import dev.platform.identity.domain.Username;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

/** Admin accounts (ADMIN_USERNAMES / ADMIN_EMAILS): never charged, hidden daily cap. */
class AdminEntitlementTest {

  // 2026-11-25 10:00 in Ho Chi Minh
  static final Instant START = Instant.parse("2026-11-25T03:00:00Z");
  static final String ADMIN_NAME = "local-test-admin";
  static final String ADMIN_EMAIL = "admin@example.test";

  InMemoryLedger ledger = new InMemoryLedger();
  InMemoryPorts.Accounts accounts = new InMemoryPorts.Accounts();
  InMemoryPorts.Credentials credentials = new InMemoryPorts.Credentials();
  InMemoryPorts.AdminUses adminUses = new InMemoryPorts.AdminUses();
  InMemoryPorts.Profiles profiles = new InMemoryPorts.Profiles();
  InMemoryPorts.Relatives relativeRows = new InMemoryPorts.Relatives();
  AstroProfileRepositoryPort astroProfiles = mock(AstroProfileRepositoryPort.class);
  MagicLinkUseCaseTest.MutableClock clock = new MagicLinkUseCaseTest.MutableClock(START);
  EntitlementUseCase useCase;
  PaymentGrantUseCase payments;

  @BeforeEach
  void setUp() {
    useCase = useCase(AdminPolicy.parse(ADMIN_NAME, ADMIN_EMAIL, 3));
    payments =
        new PaymentGrantUseCase(ledger, ledger, clock, TransactionOperations.withoutTransaction());
  }

  private EntitlementUseCase useCase(AdminPolicy policy) {
    return new EntitlementUseCase(
        ledger,
        profiles,
        astroProfiles,
        accounts,
        credentials,
        policy,
        adminUses,
        EntitlementUseCaseTest.relativeUseCase(relativeRows, profiles, clock),
        clock,
        TransactionOperations.withoutTransaction());
  }

  /** An account in both fakes, with a profile, a credit and optionally a login name / email. */
  private UUID account(Site site, String username, String verifiedEmail) {
    UUID id =
        accounts.create(site, verifiedEmail == null ? null : new Email(verifiedEmail), null, START);
    ledger.accounts.put(id, site);
    if (username != null) {
      credentials.insert(site, id, new Username(username), "hash", null, START);
    }
    profiles.insert(
        new Subject.Account(id),
        new StoredProfile(UUID.randomUUID(), "Me", new byte[] {1}, 1, Calendar.VN),
        START);
    when(astroProfiles.find(new Subject.Account(id)))
        .thenReturn(
            Optional.of(
                new AstroProfileRepositoryPort.Stored(
                    UUID.randomUUID(), "Me", new byte[] {1}, 1, "equal")));
    payments.grant(UUID.randomUUID(), UUID.randomUUID(), id, "CREDIT_5", site);
    return id;
  }

  private boolean admin(UUID id) {
    return useCase.view(new Subject.Account(id)).admin();
  }

  private int credits(UUID id) {
    return useCase.view(new Subject.Account(id)).credits();
  }

  @Test
  void a_listed_username_asks_without_spending_anything_and_writes_no_ledger_row() {
    UUID id = account(Site.TUVI, ADMIN_NAME, null);
    int entries = ledger.entries.size();

    for (int i = 0; i < 3; i++) {
      ConsumeResult result = useCase.consume(id, UUID.randomUUID(), "TaiLoc", Site.TUVI);
      assertThat(result.source()).isEqualTo(CreditSource.ADMIN);
      assertThat(result.creditsLeft()).isEqualTo(5);
    }

    assertThat(credits(id)).isEqualTo(5);
    assertThat(admin(id)).isTrue();
    assertThat(ledger.entries).hasSize(entries);
    assertThat(adminUses.rows).hasSize(3);
    // same rule as a paid question: the birth data locks
    assertThat(ledger.birthLocked).containsKey(id);
  }

  @Test
  void a_listed_verified_email_is_an_admin_too() {
    UUID id = account(Site.TUVI, null, "Admin@Example.test");

    assertThat(admin(id)).isTrue();
    assertThat(useCase.consume(id, UUID.randomUUID(), "SuNghiep").source())
        .isEqualTo(CreditSource.ADMIN);
    assertThat(credits(id)).isEqualTo(5);
  }

  @Test
  void an_unverified_pending_email_never_makes_an_admin() {
    // a password sign-up that typed the admin address: it waits in pending_email for its link
    UUID id = account(Site.TUVI, "someone-else", null);
    credentials.setPendingEmail(id, new Email(ADMIN_EMAIL), START);

    assertThat(admin(id)).isFalse();
    assertThat(useCase.consume(id, UUID.randomUUID(), "TaiLoc").source())
        .isEqualTo(CreditSource.CREDIT);
    assertThat(credits(id)).isEqualTo(4);
  }

  @Test
  void other_usernames_guests_and_astro_accounts_with_the_admin_name_or_email_are_not_admins() {
    UUID other = account(Site.TUVI, "not-an-admin", "other@example.test");
    UUID astroName = account(Site.ASTRO, ADMIN_NAME, null);
    UUID astroEmail = account(Site.ASTRO, null, ADMIN_EMAIL);

    for (UUID id : new UUID[] {other, astroName, astroEmail}) {
      assertThat(admin(id)).isFalse();
      assertThat(useCase.consume(id, UUID.randomUUID(), "TaiLoc").source())
          .isEqualTo(CreditSource.CREDIT);
      assertThat(credits(id)).isEqualTo(4);
    }
    assertThat(adminUses.rows).isEmpty();
    // a guest has no entitlements at all, so no admin view either
    assertThatThrownBy(() -> useCase.view(new Subject.Guest(UUID.randomUUID())))
        .isInstanceOf(ForbiddenException.class);
  }

  @Test
  void without_config_nobody_is_an_admin() {
    useCase = useCase(AdminPolicy.parse("", "", 200));
    UUID id = account(Site.TUVI, ADMIN_NAME, ADMIN_EMAIL);

    assertThat(admin(id)).isFalse();
    assertThat(useCase.consume(id, UUID.randomUUID(), "TaiLoc").source())
        .isEqualTo(CreditSource.CREDIT);
  }

  @Test
  void the_hidden_daily_cap_stops_an_admin_and_resets_at_vietnam_midnight() {
    UUID id = account(Site.TUVI, ADMIN_NAME, null);
    UUID refunded = UUID.randomUUID();
    useCase.consume(id, refunded, "TaiLoc");
    useCase.refund(refunded);
    useCase.consume(id, UUID.randomUUID(), "TaiLoc");
    useCase.consume(id, UUID.randomUUID(), "TaiLoc");

    // refunded ones count too: each may have cost a model call
    assertThatThrownBy(() -> useCase.consume(id, UUID.randomUUID(), "TaiLoc"))
        .isInstanceOfSatisfying(
            CreditConflictException.class, e -> assertThat(e.reason()).isEqualTo("daily_cap"));
    assertThat(credits(id)).isEqualTo(5);

    clock.advance(Duration.ofHours(14)); // 00:00 the next day in Ho Chi Minh
    assertThat(useCase.consume(id, UUID.randomUUID(), "TaiLoc").source())
        .isEqualTo(CreditSource.ADMIN);
  }

  @Test
  void admin_consume_is_idempotent_and_a_refund_is_a_no_op_that_blocks_reuse() {
    UUID id = account(Site.TUVI, ADMIN_NAME, null);
    UUID reading = UUID.randomUUID();

    assertThat(useCase.consume(id, reading, "TaiLoc").source()).isEqualTo(CreditSource.ADMIN);
    assertThat(useCase.consume(id, reading, "TaiLoc").source()).isEqualTo(CreditSource.ADMIN);
    assertThat(adminUses.rows).hasSize(1);

    useCase.refund(reading, Site.TUVI);
    useCase.refund(reading);
    assertThat(credits(id)).isEqualTo(5);
    assertThatThrownBy(() -> useCase.consume(id, reading, "TaiLoc"))
        .isInstanceOfSatisfying(
            CreditConflictException.class,
            e -> assertThat(e.reason()).isEqualTo("reading_refunded"));
  }

  @Test
  void another_account_cannot_reuse_an_admin_reading_id_and_astro_cannot_refund_it() {
    UUID id = account(Site.TUVI, ADMIN_NAME, null);
    UUID other = account(Site.TUVI, "someone", null);
    UUID reading = UUID.randomUUID();
    useCase.consume(id, reading, "TaiLoc");

    assertThatThrownBy(() -> useCase.consume(other, reading, "TaiLoc"))
        .isInstanceOfSatisfying(
            CreditConflictException.class,
            e -> assertThat(e.reason()).isEqualTo("reading_conflict"));
    assertThatThrownBy(() -> useCase.refund(reading, Site.ASTRO))
        .isInstanceOf(ConsumptionNotFoundException.class);
    assertThatThrownBy(() -> useCase.refund(UUID.randomUUID()))
        .isInstanceOf(ConsumptionNotFoundException.class);
  }

  @Test
  void an_admin_still_needs_a_chart_profile() {
    UUID id = accounts.create(Site.TUVI, null, null, START);
    ledger.accounts.put(id, Site.TUVI);
    credentials.insert(Site.TUVI, id, new Username(ADMIN_NAME), "hash", null, START);

    assertThatThrownBy(() -> useCase.consume(id, UUID.randomUUID(), "TaiLoc"))
        .isInstanceOfSatisfying(
            CreditConflictException.class, e -> assertThat(e.reason()).isEqualTo("no_profile"));
    assertThat(adminUses.rows).isEmpty();
  }

  @Test
  void an_admin_asks_about_a_relative_without_a_pass_and_locks_only_the_relative() {
    UUID id = account(Site.TUVI, ADMIN_NAME, null);
    UUID mother =
        EntitlementUseCaseTest.relativeUseCase(relativeRows, profiles, clock)
            .create(id, EntitlementUseCaseTest.mother())
            .id();

    ConsumeResult result = useCase.consume(id, UUID.randomUUID(), "SucKhoe", Site.TUVI, mother);

    assertThat(result.source()).isEqualTo(CreditSource.ADMIN);
    assertThat(credits(id)).isEqualTo(5);
    assertThat(relativeRows.lockedAt).containsOnlyKeys(mother);
    assertThat(ledger.birthLocked).doesNotContainKey(id);
  }
}
