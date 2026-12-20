package dev.platform.identity.application;

import dev.platform.identity.domain.AdminPolicy;
import dev.platform.identity.domain.AstroTopic;
import dev.platform.identity.domain.ConsumeDecision;
import dev.platform.identity.domain.CreditSource;
import dev.platform.identity.domain.Entitlements;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import dev.platform.identity.domain.Topic;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Spending and returning units. Every balance change first takes the account's row lock, so
 * concurrent consumes of the last credit are serialised and the balance never goes negative.
 */
public class EntitlementUseCase implements EntitlementGrantPort {

  public static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final int LEDGER_PAGE = 50;

  private final LedgerPort ledger;
  private final ProfileRepositoryPort profiles;
  private final AstroProfileRepositoryPort astroProfiles;
  private final AccountRepositoryPort accounts;
  private final CredentialRepositoryPort credentials;
  private final AdminPolicy admins;
  private final AdminUsePort adminUses;
  private final RelativeUseCase relatives;
  private final Clock clock;
  private final TransactionOperations tx;

  public EntitlementUseCase(
      LedgerPort ledger,
      ProfileRepositoryPort profiles,
      AstroProfileRepositoryPort astroProfiles,
      AccountRepositoryPort accounts,
      CredentialRepositoryPort credentials,
      AdminPolicy admins,
      AdminUsePort adminUses,
      RelativeUseCase relatives,
      Clock clock,
      TransactionOperations tx) {
    this.ledger = ledger;
    this.profiles = profiles;
    this.astroProfiles = astroProfiles;
    this.accounts = accounts;
    this.credentials = credentials;
    this.admins = admins;
    this.adminUses = adminUses;
    this.relatives = relatives;
    this.clock = clock;
    this.tx = tx;
  }

  /**
   * Whether the account is an admin: decided only from server config against the account's site,
   * its username/password login name and its verified email (account.email; a pending email that
   * waits for its link is never read). Nothing from the request takes part.
   */
  private boolean isAdmin(UUID accountId, Site site) {
    if (admins.empty() || site != Site.TUVI) {
      return false;
    }
    return admins.isAdmin(
        site,
        credentials
            .findByAccount(accountId)
            .map(CredentialRepositoryPort.StoredCredential::username),
        accounts.findEmail(accountId));
  }

  /** Once per account: the unique {@code (signup_bonus, account id)} key. */
  @Override
  public void signupBonus(UUID accountId) {
    tx.executeWithoutResult(
        status -> {
          if (ledger.lockAccount(accountId).isEmpty()) {
            throw new AccountNotFoundException();
          }
          ledger.append(
              new LedgerPort.NewEntry(
                  accountId,
                  1,
                  CreditSource.CREDIT,
                  null,
                  "signup_bonus",
                  accountId.toString(),
                  null,
                  clock.instant()));
        });
  }

  public EntitlementView view(Subject subject) {
    UUID accountId = account(subject);
    Instant now = clock.instant();
    Entitlements e = tx.execute(status -> load(accountId, now));
    EntitlementView.PassView pass =
        e.activePass(now)
            .map(p -> new EntitlementView.PassView(p.kind(), p.endsAt(), p.questionsLeft()))
            .orElse(null);
    List<String> features = new ArrayList<>();
    if (pass != null) {
      features.add("daily_detail");
      if (pass.kind().yearly()) {
        features.add("yearly_reading");
      }
    }
    if (e.hasActiveFamily(now)) {
      features.add("family");
    }
    boolean admin = accounts.siteOf(accountId).map(site -> isAdmin(accountId, site)).orElse(false);
    return new EntitlementView(e.credits(), pass, List.copyOf(features), admin);
  }

  public List<LedgerEntryView> ledger(Subject subject) {
    UUID accountId = account(subject);
    return tx.execute(status -> ledger.recent(accountId, LEDGER_PAGE)).stream()
        .map(e -> new LedgerEntryView(e.delta(), e.source(), e.reason(), e.topic(), e.createdAt()))
        .toList();
  }

  /**
   * Spends one unit for the reading; a repeated reading id answers the same result without a second
   * charge. Needs a chart profile; the first success locks the account's birth data.
   */
  public ConsumeResult consume(UUID accountId, UUID readingId, String topic) {
    return consume(accountId, readingId, topic, null);
  }

  public ConsumeResult consume(UUID accountId, UUID readingId, String topic, Site expectedSite) {
    return consume(accountId, readingId, topic, expectedSite, null);
  }

  /**
   * With {@code relativeId} the question is about one of the account's relatives: an id that is not
   * the account's is {@link ProfileNotFoundException}, only a family pass pays ({@code
   * family_pass_required} otherwise), the account's own chart profile is not needed, and the first
   * success locks the relative's birth (inside this transaction, under the account row lock)
   * instead of the account's.
   */
  public ConsumeResult consume(
      UUID accountId, UUID readingId, String topic, Site expectedSite, UUID relativeId) {
    return tx.execute(
        status -> {
          Site site = ledger.lockAccount(accountId).orElseThrow(AccountNotFoundException::new);
          if (expectedSite != null && expectedSite != site) {
            throw new AccountNotFoundException();
          }
          Enum<?>[] topics = site == Site.ASTRO ? AstroTopic.values() : Topic.values();
          if (Arrays.stream(topics).noneMatch(value -> value.name().equals(topic))) {
            throw new InvalidCreditTopicException();
          }
          if (relativeId != null && !relatives.owns(accountId, relativeId)) {
            throw new ProfileNotFoundException();
          }
          Instant now = clock.instant();
          var adminUse = adminUses.find(readingId);
          if (adminUse.isPresent()) {
            if (!adminUse.get().accountId().equals(accountId)) {
              throw new CreditConflictException("reading_conflict");
            }
            if (adminUse.get().refundedAt() != null) {
              throw new CreditConflictException("reading_refunded");
            }
            return new ConsumeResult(CreditSource.ADMIN, load(accountId, now).credits());
          }
          var existing = ledger.find("consume", readingId.toString());
          if (existing.isPresent()) {
            if (!existing.get().accountId().equals(accountId)) {
              throw new CreditConflictException("reading_conflict");
            }
            if (ledger.find("refund", readingId.toString()).isPresent()) {
              // The unit went back: a retry must use a new reading id, not get a free 200.
              throw new CreditConflictException("reading_refunded");
            }
            return new ConsumeResult(existing.get().source(), load(accountId, now).credits());
          }
          Subject.Account owner = new Subject.Account(accountId);
          boolean hasProfile =
              relativeId != null
                  || (site == Site.ASTRO
                      ? astroProfiles.find(owner).isPresent()
                      : profiles.find(owner).isPresent());
          if (!hasProfile) {
            throw new CreditConflictException("no_profile");
          }
          if (isAdmin(accountId, site)) {
            return consumeAsAdmin(accountId, readingId, topic, now, relativeId);
          }
          Entitlements e = load(accountId, now);
          return switch (e.decide(now, VIETNAM, relativeId != null)) {
            case ConsumeDecision.Denied denied ->
                throw new CreditConflictException(denied.reason());
            case ConsumeDecision.Use use -> {
              boolean written =
                  ledger.append(
                      new LedgerPort.NewEntry(
                          accountId,
                          -1,
                          use.source(),
                          use.passId(),
                          "consume",
                          readingId.toString(),
                          topic,
                          now));
              if (!written) {
                throw new CreditConflictException("reading_conflict");
              }
              lockBirth(accountId, relativeId, now);
              int left = use.source() == CreditSource.CREDIT ? e.credits() - 1 : e.credits();
              yield new ConsumeResult(use.source(), left);
            }
          };
        });
  }

  /**
   * An admin's question: checked before passes and credits, never a ledger row and never a balance
   * change; only the hidden daily cap (every admin question of the Vietnam day, refunded ones
   * included, since each may have cost a model call). Runs under the account row lock, so
   * concurrent consumes cannot pass the cap together.
   */
  private ConsumeResult consumeAsAdmin(
      UUID accountId, UUID readingId, String topic, Instant now, UUID relativeId) {
    int today = adminUses.countSince(accountId, Entitlements.startOfDay(now, VIETNAM));
    if (admins.decide(today) instanceof ConsumeDecision.Denied denied) {
      throw new CreditConflictException(denied.reason());
    }
    if (!adminUses.record(accountId, readingId, topic, now)) {
      throw new CreditConflictException("reading_conflict");
    }
    lockBirth(accountId, relativeId, now);
    return new ConsumeResult(CreditSource.ADMIN, load(accountId, now).credits());
  }

  /** The account's own birth, or the relative's when the question is about one. */
  private void lockBirth(UUID accountId, UUID relativeId, Instant now) {
    if (relativeId == null) {
      ledger.lockBirth(accountId, now);
    } else {
      relatives.lockBirth(accountId, relativeId, now);
    }
  }

  /**
   * Returns the unit to the source it came from. Repeats are no-ops; an unknown reading is 404. An
   * admin question has nothing to return: it is only marked refunded.
   */
  public void refund(UUID readingId) {
    refund(readingId, null);
  }

  public void refund(UUID readingId, Site expectedSite) {
    tx.executeWithoutResult(
        status -> {
          var consumedOrNot = ledger.find("consume", readingId.toString());
          if (consumedOrNot.isEmpty()) {
            var adminUse = adminUses.find(readingId).orElseThrow(ConsumptionNotFoundException::new);
            var site = ledger.lockAccount(adminUse.accountId());
            if (expectedSite != null && site.filter(expectedSite::equals).isEmpty()) {
              throw new ConsumptionNotFoundException();
            }
            adminUses.markRefunded(readingId, clock.instant());
            return;
          }
          var consumed = consumedOrNot.get();
          var site = ledger.lockAccount(consumed.accountId());
          if (expectedSite != null && site.filter(expectedSite::equals).isEmpty()) {
            throw new ConsumptionNotFoundException();
          }
          ledger.append(
              new LedgerPort.NewEntry(
                  consumed.accountId(),
                  -consumed.delta(),
                  consumed.source(),
                  consumed.passId(),
                  "refund",
                  readingId.toString(),
                  consumed.topic(),
                  clock.instant()));
        });
  }

  /** Takes back credits of a refunded purchase. Repeats are no-ops; spent credits are 409. */
  public void reverse(UUID accountId, UUID orderId, int credits) {
    tx.executeWithoutResult(
        status -> {
          if (ledger.lockAccount(accountId).isEmpty()) {
            throw new AccountNotFoundException();
          }
          if (ledger.find("reversal", orderId.toString()).isPresent()) {
            return;
          }
          Instant now = clock.instant();
          if (load(accountId, now).credits() < credits) {
            throw new CreditConflictException("insufficient_credits");
          }
          ledger.append(
              new LedgerPort.NewEntry(
                  accountId,
                  -credits,
                  CreditSource.CREDIT,
                  null,
                  "reversal",
                  orderId.toString(),
                  null,
                  now));
        });
  }

  private Entitlements load(UUID accountId, Instant now) {
    return ledger.load(accountId, Entitlements.startOfDay(now, VIETNAM));
  }

  private static UUID account(Subject subject) {
    if (subject instanceof Subject.Account a) {
      return a.id();
    }
    throw new ForbiddenException();
  }
}
