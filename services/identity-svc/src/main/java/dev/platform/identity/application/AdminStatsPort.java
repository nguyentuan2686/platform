package dev.platform.identity.application;

import dev.platform.identity.application.AdminStatsUseCase.AccountSummary;
import dev.platform.identity.application.AdminStatsUseCase.PassRow;
import dev.platform.identity.domain.Site;
import dev.platform.starter.stats.DailyCounts;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Read-only aggregates over the identity tables of one site, for the owner's dashboard. */
public interface AdminStatsPort {

  /** A metric counted (or summed) per Vietnam day. */
  enum Metric {
    /** {@code account.created_at}. */
    ACCOUNTS,
    /** {@code guest.created_at}; merged guests still count. */
    GUESTS,
    /** Sessions created for an account. */
    SIGN_INS,
    /** Positive purchase and signup-bonus credit deltas. */
    CREDITS_GRANTED,
    /** Minus the CREDIT consume deltas, net of the refunds that gave them back. */
    CREDITS_CONSUMED,
    /** Minus the reversal deltas: purchased credits taken back after a refunded order. */
    CREDITS_REVERSED,
    /** Uncharged admin questions not refunded. */
    ADMIN_QUESTIONS,
    /** Share links created. */
    SHARES
  }

  /** Per-day values since {@code since} and the all-time total. */
  DailyCounts daily(Metric metric, Site site, Instant since);

  /** Accounts per login method: google, facebook, password, email_only. */
  Map<String, Long> accountsByMethod(Site site);

  /** The sum of every CREDIT delta of the site's accounts. */
  long outstandingCredits(Site site);

  long activePasses(Site site, Instant now);

  /** Saved chart profiles of the site's accounts and guests. */
  long savedProfiles(Site site);

  /**
   * Accounts newest first; {@code like} (null = all) is a case-insensitive substring of email,
   * pending email, username or display name, or {@code exactId} is the account id.
   */
  List<AccountSummary> findAccounts(Site site, String like, UUID exactId, int offset, int limit);

  Optional<AccountSummary> findAccount(Site site, UUID id);

  /** The newest {@code limit} ledger rows of an account, newest first. */
  List<LedgerEntryView> ledger(UUID accountId, int limit);

  List<PassRow> passes(UUID accountId);

  long profiles(UUID accountId);

  long shares(UUID accountId);
}
