package dev.platform.identity.application;

import dev.platform.identity.application.AccountTokenRepositoryPort.Purpose;
import dev.platform.identity.application.AccountTokenRepositoryPort.Redeemable;
import dev.platform.identity.application.CredentialRepositoryPort.StoredCredential;
import dev.platform.identity.application.LoginMethodConflictException.Reason;
import dev.platform.identity.domain.ClientAddress;
import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.MagicLinkPolicy;
import dev.platform.identity.domain.PasswordPolicy;
import dev.platform.identity.domain.RecoveryCode;
import dev.platform.identity.domain.SessionToken;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.SiteMail;
import dev.platform.identity.domain.Subject;
import dev.platform.identity.domain.ThrottleScope;
import dev.platform.identity.domain.Username;
import java.net.URI;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Getting back into a password account: the one-time recovery code, the emailed reset link, and the
 * email verification that makes an address usable for resets. Mail rate limits are the magic-link
 * ones, and the global daily cap counts magic links and these mails together.
 */
public class AccountRecoveryUseCase {

  static final Duration VERIFY_TTL = Duration.ofHours(24);
  static final Duration RESET_TTL = Duration.ofMinutes(30);

  private static final Logger log = LoggerFactory.getLogger(AccountRecoveryUseCase.class);

  private final AccountRepositoryPort accounts;
  private final CredentialRepositoryPort credentials;
  private final AccountTokenRepositoryPort tokens;
  private final MagicLinkRepositoryPort magicLinks;
  private final SessionRepositoryPort sessions;
  private final MailerPort mailer;
  private final PasswordHasherPort hasher;
  private final PasswordPolicy policy;
  private final HumanCheckPort humanCheck;
  private final AuthThrottles throttles;
  private final AccountMergePort merges;
  private final ClientKeyerPort mailClientKeyer;
  private final Clock clock;
  private final RandomGenerator random;
  private final SiteMailSettings siteMail;
  private final int dailyCap;
  private final TransactionOperations tx;

  public AccountRecoveryUseCase(
      AccountRepositoryPort accounts,
      CredentialRepositoryPort credentials,
      AccountTokenRepositoryPort tokens,
      MagicLinkRepositoryPort magicLinks,
      SessionRepositoryPort sessions,
      MailerPort mailer,
      PasswordHasherPort hasher,
      PasswordPolicy policy,
      HumanCheckPort humanCheck,
      AuthThrottles throttles,
      AccountMergePort merges,
      ClientKeyerPort mailClientKeyer,
      Clock clock,
      RandomGenerator random,
      SiteMailSettings siteMail,
      int dailyCap,
      TransactionOperations tx) {
    this.accounts = accounts;
    this.credentials = credentials;
    this.tokens = tokens;
    this.magicLinks = magicLinks;
    this.sessions = sessions;
    this.mailer = mailer;
    this.hasher = hasher;
    this.policy = policy;
    this.humanCheck = humanCheck;
    this.throttles = throttles;
    this.merges = merges;
    this.mailClientKeyer = mailClientKeyer;
    this.clock = clock;
    this.random = random;
    this.siteMail = siteMail;
    this.dailyCap = MagicLinkPolicy.requireValidDailyCap(dailyCap);
    this.tx = tx;
  }

  public record RecoverCommand(
      String username,
      String recoveryCode,
      String newPassword,
      String humanToken,
      Optional<UUID> guestId,
      Optional<String> clientIp) {

    @Override
    public String toString() {
      return "RecoverCommand[redacted]";
    }
  }

  public record Recovered(LoginResult login, RecoveryCode recoveryCode) {}

  /**
   * Sets a new password with the recovery code, which is then replaced by a new one. Every session
   * of the account is revoked. Unknown username and wrong code answer the same 401.
   */
  public Recovered recover(RecoverCommand c) {
    Optional<ClientKey> user = throttles.userKey(c.username());
    Optional<ClientKey> ip = throttles.ipKey(c.clientIp());
    throttles.check(ThrottleScope.RECOVER_USER, user);
    throttles.check(ThrottleScope.RECOVER_IP, ip);
    Optional<Username> username = PasswordAuthUseCase.parseUsername(c.username());
    policy.check(c.newPassword(), username.orElse(null), "new_password");
    humanCheck.verify(c.humanToken(), c.clientIp());
    Optional<StoredCredential> credential = username.flatMap(credentials::findByUsername);
    Optional<RecoveryCode> code = RecoveryCode.parse(c.recoveryCode());
    boolean ok =
        credential.isPresent()
            && code.isPresent()
            && credential.get().recoverySha256() != null
            && MessageDigest.isEqual(credential.get().recoverySha256(), code.get().sha256());
    if (!ok) {
      throttles.fail(ThrottleScope.RECOVER_USER, user);
      throttles.fail(ThrottleScope.RECOVER_IP, ip);
      throw new UnauthenticatedException();
    }
    String hash = hasher.hash(c.newPassword());
    RecoveryCode next = RecoveryCode.generate(random);
    Instant now = clock.instant();
    UUID accountId = credential.get().accountId();
    byte[] presented = code.get().sha256();
    LoginResult login =
        tx.execute(
            status -> {
              // Re-checked under the transaction: a concurrent recovery with the same code loses.
              StoredCredential current =
                  credentials.findByAccount(accountId).orElseThrow(UnauthenticatedException::new);
              if (current.recoverySha256() == null
                  || !MessageDigest.isEqual(current.recoverySha256(), presented)) {
                throw new UnauthenticatedException();
              }
              credentials.updatePassword(accountId, hash, now);
              credentials.updateRecoveryCode(accountId, next.sha256(), now);
              sessions.revokeAccountSessions(accountId, null, now);
              // Task 4b: request site (recover-by-username still finds tử vi credentials only)
              return openSession(Site.TUVI, accountId, c.guestId(), now);
            });
    throttles.clear(ThrottleScope.RECOVER_USER, user);
    return new Recovered(login, next);
  }

  /**
   * Mails a reset link to the verified email of a password account of the site, found by username
   * or email. Always returns normally (the caller answers 202 either way), except when the global
   * daily mail cap is reached, which is checked before any lookup and so reveals nothing. A failed
   * send is logged, never surfaced: a 503 would tell that the account exists.
   */
  public void requestReset(
      Site site, String login, String lang, String humanToken, Optional<String> clientIp) {
    humanCheck.verify(humanToken, clientIp);
    Instant now = clock.instant();
    requireUnderDailyCap(now);
    Optional<Target> target = resetTarget(site, login);
    if (target.isEmpty()) {
      return;
    }
    Optional<SessionToken> token =
        tx.execute(
            status ->
                issueToken(
                    target.get().accountId(),
                    Purpose.RESET_PASSWORD,
                    target.get().email(),
                    clientIp,
                    RESET_TTL,
                    now));
    if (token.isEmpty()) {
      return;
    }
    try {
      mailer.sendPasswordReset(
          site,
          target.get().email(),
          link(site, SiteMail.Kind.PASSWORD_RESET, lang, token.get()),
          lang);
    } catch (MailDeliveryException e) {
      log.warn("password reset mail not sent"); // the adapter logged the failure class
    }
  }

  /**
   * Sets a new password from a reset link of the site; every session of the account is revoked. A
   * link of an account on the other site is an invalid token and stays unused.
   */
  public LoginResult resetPassword(
      Site site, String rawToken, String newPassword, Optional<UUID> guestId) {
    SessionToken token = SessionToken.parse(rawToken).orElseThrow(UnauthenticatedException::new);
    Instant now = clock.instant();
    Redeemable redeemable =
        tokens
            .find(token.sha256(), Purpose.RESET_PASSWORD, now)
            .filter(r -> onSite(r.accountId(), site))
            .orElseThrow(UnauthenticatedException::new);
    StoredCredential credential =
        credentials
            .findByAccount(redeemable.accountId())
            .orElseThrow(UnauthenticatedException::new);
    policy.check(newPassword, credential.username(), "new_password");
    String hash = hasher.hash(newPassword);
    return tx.execute(
        status -> {
          if (!tokens.consume(token.sha256(), Purpose.RESET_PASSWORD, now)) {
            throw new UnauthenticatedException();
          }
          credentials.updatePassword(redeemable.accountId(), hash, now);
          sessions.revokeAccountSessions(redeemable.accountId(), null, now);
          return openSession(site, redeemable.accountId(), guestId, now);
        });
  }

  /**
   * Records the email as pending and mails its verification link (to the site's page). Never throws
   * for mail trouble: the outcome says whether a mail went out.
   */
  public EmailVerification sendVerification(
      Site site, UUID accountId, Email email, String lang, Optional<String> clientIp) {
    Instant now = clock.instant();
    try {
      requireUnderDailyCap(now);
      Optional<SessionToken> token =
          tx.execute(
              status -> {
                credentials.setPendingEmail(accountId, email, now);
                return issueToken(
                    accountId, Purpose.VERIFY_EMAIL, email, clientIp, VERIFY_TTL, now);
              });
      if (token.isEmpty()) {
        return EmailVerification.NOT_SENT;
      }
      mailer.sendEmailVerification(
          site, email, link(site, SiteMail.Kind.VERIFY_EMAIL, lang, token.get()), lang);
      return EmailVerification.SENT;
    } catch (MailDeliveryException | MailCapReachedException e) {
      log.warn("verification mail not sent: {}", e.getClass().getSimpleName());
      return EmailVerification.NOT_SENT;
    }
  }

  /** The account page sets (or replaces) the email of a password account of the site. */
  public EmailVerification changeEmail(
      Site site, UUID accountId, String rawEmail, String lang, Optional<String> clientIp) {
    Email email =
        PasswordAuthUseCase.parseEmail(rawEmail)
            .orElseThrow(
                () ->
                    new dev.platform.identity.domain.CredentialValidationException(
                        "email", "email is required"));
    if (credentials.findByAccount(accountId).isEmpty()) {
      throw new LoginMethodConflictException(Reason.NO_CREDENTIAL);
    }
    return sendVerification(site, accountId, email, lang, clientIp);
  }

  /**
   * Redeems a verification link of the site: the pending email becomes the account's (never taken
   * over from another account of the site). A link of an account on the other site is an invalid
   * token and stays unused.
   */
  public void verifyEmail(Site site, String rawToken) {
    SessionToken token = SessionToken.parse(rawToken).orElseThrow(UnauthenticatedException::new);
    Instant now = clock.instant();
    tx.executeWithoutResult(
        status -> {
          Redeemable redeemable =
              tokens
                  .find(token.sha256(), Purpose.VERIFY_EMAIL, now)
                  .filter(r -> onSite(r.accountId(), site))
                  .orElseThrow(UnauthenticatedException::new);
          if (!tokens.consume(token.sha256(), Purpose.VERIFY_EMAIL, now)) {
            throw new UnauthenticatedException();
          }
          if (!accounts.setEmail(redeemable.accountId(), redeemable.email())) {
            throw new LoginMethodConflictException(Reason.EMAIL_IN_USE);
          }
          credentials.setPendingEmail(redeemable.accountId(), null, now);
        });
  }

  private record Target(UUID accountId, Email email) {}

  private Optional<Target> resetTarget(Site site, String login) {
    if (login == null || login.isBlank()) {
      return Optional.empty();
    }
    Optional<UUID> accountId;
    if (login.contains("@")) {
      try {
        accountId = accounts.findByEmail(site, new Email(login));
      } catch (IllegalArgumentException e) {
        // catch-ok: untrusted input; not an address, so nothing to send (same answer)
        return Optional.empty();
      }
    } else {
      accountId =
          PasswordAuthUseCase.parseUsername(login)
              .flatMap(credentials::findByUsername)
              .map(StoredCredential::accountId);
    }
    return accountId
        .filter(id -> onSite(id, site))
        .filter(id -> credentials.findByAccount(id).isPresent())
        .flatMap(id -> accounts.findEmail(id).map(e -> new Target(id, e)));
  }

  /** Whether the account belongs to the site (a token of the other site is never redeemed). */
  private boolean onSite(UUID accountId, Site site) {
    return accounts.siteOf(accountId).filter(site::equals).isPresent();
  }

  /** Saves a token unless a per-account or per-client limit says no (silently: empty). */
  private Optional<SessionToken> issueToken(
      UUID accountId,
      Purpose purpose,
      Email email,
      Optional<String> clientIp,
      Duration ttl,
      Instant now) {
    tokens.lock(accountId);
    if (!MagicLinkPolicy.allows(
        tokens.requestTimesSince(accountId, MagicLinkPolicy.windowStart(now)), now)) {
      return Optional.empty();
    }
    Optional<ClientKey> client =
        clientIp.flatMap(ClientAddress::normalize).map(mailClientKeyer::key);
    if (client.isPresent()) {
      long sent =
          tokens.countForClientSince(client.get(), MagicLinkPolicy.dailyWindowStart(now))
              + magicLinks.countForClientSince(client.get(), MagicLinkPolicy.dailyWindowStart(now));
      if (!MagicLinkPolicy.underClientCap(sent)) {
        return Optional.empty();
      }
    }
    SessionToken token = SessionToken.generate(random);
    tokens.save(
        new AccountTokenRepositoryPort.PendingToken(
            token.sha256(), accountId, purpose, email, client.orElse(null), now, now.plus(ttl)));
    return Optional.of(token);
  }

  private void requireUnderDailyCap(Instant now) {
    Instant since = MagicLinkPolicy.dailyWindowStart(now);
    if (!MagicLinkPolicy.underDailyCap(
        magicLinks.countSince(since) + tokens.countSince(since), dailyCap)) {
      throw new MailCapReachedException();
    }
  }

  private URI link(Site site, SiteMail.Kind kind, String lang, SessionToken token) {
    return siteMail.of(site).link(site, kind, lang, token.value());
  }

  private LoginResult openSession(Site site, UUID accountId, Optional<UUID> guestId, Instant now) {
    guestId.ifPresent(
        g -> {
          merges.mergeGuest(g, accountId);
          sessions.revokeGuestSessions(g, now);
        });
    IssuedSession session =
        Sessions.issue(
            sessions,
            random,
            new Subject.Account(accountId),
            site,
            MagicLinkUseCase.ACCOUNT_SESSION_TTL,
            now);
    return new LoginResult(session, false);
  }
}
