package dev.platform.identity.application;

import dev.platform.identity.application.CredentialRepositoryPort.StoredCredential;
import dev.platform.identity.application.LoginMethodConflictException.Reason;
import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.CredentialValidationException;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.PasswordPolicy;
import dev.platform.identity.domain.RecoveryCode;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import dev.platform.identity.domain.ThrottleScope;
import dev.platform.identity.domain.Username;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Username/password sign-up and login, and the password settings of a logged-in account. Errors
 * never tell whether a username exists (except "taken" at sign-up, which cannot be hidden). Slow
 * hashing always runs outside a transaction.
 */
public class PasswordAuthUseCase {

  private final AccountRepositoryPort accounts;
  private final CredentialRepositoryPort credentials;
  private final SessionRepositoryPort sessions;
  private final PasswordHasherPort hasher;
  private final PasswordPolicy policy;
  private final HumanCheckPort humanCheck;
  private final AuthThrottles throttles;
  private final AccountMergePort merges;
  private final EntitlementGrantPort grants;
  private final AccountRecoveryUseCase recovery;
  private final Clock clock;
  private final RandomGenerator random;
  private final TransactionOperations tx;

  public PasswordAuthUseCase(
      AccountRepositoryPort accounts,
      CredentialRepositoryPort credentials,
      SessionRepositoryPort sessions,
      PasswordHasherPort hasher,
      PasswordPolicy policy,
      HumanCheckPort humanCheck,
      AuthThrottles throttles,
      AccountMergePort merges,
      EntitlementGrantPort grants,
      AccountRecoveryUseCase recovery,
      Clock clock,
      RandomGenerator random,
      TransactionOperations tx) {
    this.accounts = accounts;
    this.credentials = credentials;
    this.sessions = sessions;
    this.hasher = hasher;
    this.policy = policy;
    this.humanCheck = humanCheck;
    this.throttles = throttles;
    this.merges = merges;
    this.grants = grants;
    this.recovery = recovery;
    this.clock = clock;
    this.random = random;
    this.tx = tx;
  }

  public record SignupCommand(
      String username,
      String password,
      String email,
      String humanToken,
      Optional<UUID> guestId,
      Optional<String> clientIp,
      String lang) {

    @Override
    public String toString() {
      return "SignupCommand[redacted]";
    }
  }

  public record Signup(LoginResult login, RecoveryCode recoveryCode, EmailVerification email) {}

  public record LoginCommand(
      String username,
      String password,
      String humanToken,
      Optional<UUID> guestId,
      Optional<String> clientIp) {

    @Override
    public String toString() {
      return "LoginCommand[redacted]";
    }
  }

  /**
   * Creates an account with a username and password (and a recovery code, always). An email, when
   * given, waits for its verification link; a mail that cannot be sent does not fail the sign-up.
   */
  public Signup signup(SignupCommand c) {
    Username username = new Username(c.username());
    policy.check(c.password(), username, "password");
    Optional<Email> email = parseEmail(c.email());
    Optional<ClientKey> ip = throttles.ipKey(c.clientIp());
    throttles.check(ThrottleScope.SIGNUP_IP, ip);
    humanCheck.verify(c.humanToken(), c.clientIp());
    if (credentials.findByUsername(username).isPresent()) {
      throw new LoginMethodConflictException(Reason.USERNAME_TAKEN);
    }
    throttles.fail(ThrottleScope.SIGNUP_IP, ip); // counts every sign-up that reaches hashing
    String hash = hasher.hash(c.password());
    RecoveryCode code = RecoveryCode.generate(random);
    Instant now = clock.instant();
    LoginResult login =
        tx.execute(
            status -> {
              // Task 4: request site (sign-up still opens tử vi accounts only)
              UUID accountId = accounts.create(Site.TUVI, null, null, now);
              if (!credentials.insert(accountId, username, hash, code.sha256(), now)) {
                throw new LoginMethodConflictException(Reason.USERNAME_TAKEN);
              }
              grants.signupBonus(accountId);
              return openSession(accountId, c.guestId(), now, true);
            });
    EmailVerification sent =
        email
            .map(
                e ->
                    recovery.sendVerification(
                        Site.TUVI, // Task 4: request site
                        login.session().subject().id(),
                        e,
                        c.lang(),
                        c.clientIp()))
            .orElse(EmailVerification.NONE);
    return new Signup(login, code, sent);
  }

  /** 401 for an unknown username and a wrong password alike, after the same hashing work. */
  public LoginResult login(LoginCommand c) {
    Optional<ClientKey> user = throttles.userKey(c.username());
    Optional<ClientKey> ip = throttles.ipKey(c.clientIp());
    throttles.check(ThrottleScope.LOGIN_USER, user);
    throttles.check(ThrottleScope.LOGIN_IP, ip);
    humanCheck.verify(c.humanToken(), c.clientIp());
    Optional<StoredCredential> credential =
        parseUsername(c.username()).flatMap(credentials::findByUsername);
    if (!verify(c.password(), credential)) {
      throttles.fail(ThrottleScope.LOGIN_USER, user);
      throttles.fail(ThrottleScope.LOGIN_IP, ip);
      throw new UnauthenticatedException();
    }
    throttles.clear(ThrottleScope.LOGIN_USER, user);
    Instant now = clock.instant();
    UUID accountId = credential.get().accountId();
    return tx.execute(status -> openSession(accountId, c.guestId(), now, false));
  }

  /** Changes the password of a logged-in account; every other session of it is revoked. */
  public void changePassword(
      UUID accountId, byte[] currentSessionSha256, String currentPassword, String newPassword) {
    StoredCredential credential = requireCredential(accountId);
    policy.check(newPassword, credential.username(), "new_password");
    requireCurrentPassword(credential, currentPassword);
    String hash = hasher.hash(newPassword);
    Instant now = clock.instant();
    tx.executeWithoutResult(
        status -> {
          credentials.updatePassword(accountId, hash, now);
          sessions.revokeAccountSessions(accountId, currentSessionSha256, now);
        });
  }

  /** A Google/Facebook account adds a username and password; returns its first recovery code. */
  public RecoveryCode addCredential(UUID accountId, String rawUsername, String password) {
    Username username = new Username(rawUsername);
    policy.check(password, username, "password");
    if (credentials.findByAccount(accountId).isPresent()) {
      throw new LoginMethodConflictException(Reason.CREDENTIAL_EXISTS);
    }
    if (credentials.findByUsername(username).isPresent()) {
      throw new LoginMethodConflictException(Reason.USERNAME_TAKEN);
    }
    String hash = hasher.hash(password);
    RecoveryCode code = RecoveryCode.generate(random);
    Instant now = clock.instant();
    tx.executeWithoutResult(
        status -> {
          if (!credentials.insert(accountId, username, hash, code.sha256(), now)) {
            throw new LoginMethodConflictException(
                credentials.findByAccount(accountId).isPresent()
                    ? Reason.CREDENTIAL_EXISTS
                    : Reason.USERNAME_TAKEN);
          }
        });
    return code;
  }

  /** A new recovery code (the old one dies), after the current password. */
  public RecoveryCode regenerateRecoveryCode(UUID accountId, String currentPassword) {
    StoredCredential credential = requireCredential(accountId);
    requireCurrentPassword(credential, currentPassword);
    RecoveryCode code = RecoveryCode.generate(random);
    Instant now = clock.instant();
    tx.executeWithoutResult(
        status -> credentials.updateRecoveryCode(accountId, code.sha256(), now));
    return code;
  }

  public LoginMethodsView loginMethods(UUID accountId) {
    Optional<StoredCredential> credential = credentials.findByAccount(accountId);
    return new LoginMethodsView(
        credential.map(c -> c.username().value()).orElse(null),
        credential.isPresent(),
        accounts.findEmail(accountId).map(Email::masked).orElse(null),
        credential.map(StoredCredential::pendingEmail).map(Email::masked).orElse(null),
        accounts.identities(accountId),
        credential.map(c -> c.recoverySha256() != null).orElse(false));
  }

  private StoredCredential requireCredential(UUID accountId) {
    return credentials
        .findByAccount(accountId)
        .orElseThrow(() -> new LoginMethodConflictException(Reason.NO_CREDENTIAL));
  }

  /** Throttled like login on the account's own username. */
  private void requireCurrentPassword(StoredCredential credential, String password) {
    Optional<ClientKey> user = throttles.userKey(credential.username().value());
    throttles.check(ThrottleScope.LOGIN_USER, user);
    if (!PasswordPolicy.plausible(password)
        || !hasher.matches(password, credential.passwordHash())) {
      throttles.fail(ThrottleScope.LOGIN_USER, user);
      throw new WrongPasswordException();
    }
  }

  private boolean verify(String password, Optional<StoredCredential> credential) {
    if (!PasswordPolicy.plausible(password)) {
      return false;
    }
    if (credential.isEmpty()) {
      hasher.burn(password);
      return false;
    }
    return hasher.matches(password, credential.get().passwordHash());
  }

  private LoginResult openSession(
      UUID accountId, Optional<UUID> guestId, Instant now, boolean created) {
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
            // Task 4/4b: request site (accounts are still looked up on tử vi only)
            Site.TUVI,
            MagicLinkUseCase.ACCOUNT_SESSION_TTL,
            now);
    return new LoginResult(session, created);
  }

  static Optional<Username> parseUsername(String raw) {
    try {
      return Optional.of(new Username(raw));
    } catch (CredentialValidationException e) {
      // catch-ok: untrusted input; a malformed name is simply unknown (same 401, same work)
      return Optional.empty();
    }
  }

  static Optional<Email> parseEmail(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    try {
      return Optional.of(new Email(raw));
    } catch (IllegalArgumentException e) {
      throw new CredentialValidationException("email", "not a valid email address");
    }
  }
}
