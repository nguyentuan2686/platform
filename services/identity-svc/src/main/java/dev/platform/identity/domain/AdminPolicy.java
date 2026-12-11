package dev.platform.identity.domain;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Who is an admin and how much an admin may ask. Admin status comes only from server config: a tử
 * vi account whose verified email is in {@code ADMIN_EMAILS} or whose username/password login name
 * is in {@code ADMIN_USERNAMES}. An admin's question is never charged (source {@code ADMIN}) but
 * stops at a hidden daily cap so a leaked session cannot burn the model budget. The configured
 * names and addresses are never printed.
 */
public record AdminPolicy(
    Set<String> usernames,
    Set<String> emails,
    Set<String> findUsernames,
    Set<String> findEmails,
    int dailyCap) {

  public static final int DEFAULT_DAILY_CAP = 200;

  public AdminPolicy {
    usernames = Set.copyOf(usernames);
    emails = Set.copyOf(emails);
    findUsernames = Set.copyOf(findUsernames);
    findEmails = Set.copyOf(findEmails);
    if (dailyCap < 1) {
      throw new IllegalArgumentException("admin daily cap must be at least 1");
    }
  }

  public static AdminPolicy none() {
    return new AdminPolicy(Set.of(), Set.of(), Set.of(), Set.of(), DEFAULT_DAILY_CAP);
  }

  /**
   * Comma-separated lists (blank entries ignored, case-insensitive, trimmed). A malformed entry
   * fails startup rather than silently dropping an admin; the message never echoes the value.
   */
  public static AdminPolicy parse(String rawUsernames, String rawEmails, int dailyCap) {
    return parse(rawUsernames, rawEmails, null, null, dailyCap);
  }

  /**
   * As above, plus the find site's own lists ({@code FIND_ADMIN_USERNAMES}, {@code
   * FIND_ADMIN_EMAILS}).
   */
  public static AdminPolicy parse(
      String rawUsernames,
      String rawEmails,
      String rawFindUsernames,
      String rawFindEmails,
      int dailyCap) {
    return new AdminPolicy(
        entries(rawUsernames, "ADMIN_USERNAMES", s -> new Username(s).value()),
        entries(rawEmails, "ADMIN_EMAILS", s -> new Email(s).value()),
        entries(rawFindUsernames, "FIND_ADMIN_USERNAMES", s -> new Username(s).value()),
        entries(rawFindEmails, "FIND_ADMIN_EMAILS", s -> new Email(s).value()),
        dailyCap);
  }

  private static Set<String> entries(String raw, String name, Function<String, String> norm) {
    if (raw == null) {
      return Set.of();
    }
    return Arrays.stream(raw.split(","))
        .map(String::strip)
        .filter(s -> !s.isEmpty())
        .map(
            s -> {
              try {
                return norm.apply(s);
              } catch (IllegalArgumentException | CredentialValidationException e) {
                throw new IllegalArgumentException(name + " has a malformed entry");
              }
            })
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * True only for an account on the tử vi or find site whose username or verified email is listed
   * for that site (the lists never cross sites). {@code verifiedEmail} must be the account's
   * verified email (never a pending one).
   */
  public boolean isAdmin(Site site, Optional<Username> username, Optional<Email> verifiedEmail) {
    if (site == null || site == Site.ASTRO) {
      return false;
    }
    Set<String> names = site == Site.FIND ? findUsernames : usernames;
    Set<String> mails = site == Site.FIND ? findEmails : emails;
    return username.map(u -> names.contains(u.value())).orElse(false)
        || verifiedEmail.map(e -> mails.contains(e.value())).orElse(false);
  }

  /** True when no admin is configured (lookups can be skipped). */
  public boolean empty() {
    return usernames.isEmpty()
        && emails.isEmpty()
        && findUsernames.isEmpty()
        && findEmails.isEmpty();
  }

  /** {@code usedToday}: the admin's questions since the start of the Vietnam day. */
  public ConsumeDecision decide(int usedToday) {
    if (usedToday >= dailyCap) {
      return new ConsumeDecision.Denied("daily_cap");
    }
    return new ConsumeDecision.Use(CreditSource.ADMIN, null);
  }

  @Override
  public String toString() {
    return "AdminPolicy[usernames="
        + usernames.size()
        + ", emails="
        + emails.size()
        + ", findUsernames="
        + findUsernames.size()
        + ", findEmails="
        + findEmails.size()
        + ", dailyCap="
        + dailyCap
        + "]";
  }
}
