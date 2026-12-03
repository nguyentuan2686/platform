package dev.platform.identity.application;

import dev.platform.identity.application.LoginMethodConflictException.Reason;
import dev.platform.identity.domain.DisplayName;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.Pkce;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Login and account linking with one external provider (Google or Facebook): authorization code
 * (with PKCE where the provider uses it), reusing the magic-link account and session path. One
 * instance per provider.
 */
public class OidcLoginUseCase {

  static final Duration STATE_TTL = Duration.ofMinutes(10);

  private final AccountRepositoryPort accounts;
  private final SessionRepositoryPort sessions;
  private final OidcLoginRepositoryPort logins;
  private final OidcPort oidc;
  private final AccountMergePort merges;
  private final EntitlementGrantPort grants;
  private final Clock clock;
  private final RandomGenerator random;
  private final Map<Site, Set<URI>> allowedRedirects;
  private final TransactionOperations tx;
  private final CredentialRepositoryPort credentials;

  public OidcLoginUseCase(
      AccountRepositoryPort accounts,
      SessionRepositoryPort sessions,
      OidcLoginRepositoryPort logins,
      OidcPort oidc,
      AccountMergePort merges,
      EntitlementGrantPort grants,
      Clock clock,
      RandomGenerator random,
      Map<Site, Set<URI>> allowedRedirects,
      TransactionOperations tx,
      CredentialRepositoryPort credentials) {
    this.accounts = accounts;
    this.sessions = sessions;
    this.logins = logins;
    this.oidc = oidc;
    this.merges = merges;
    this.grants = grants;
    this.clock = clock;
    this.random = random;
    this.allowedRedirects = Map.copyOf(allowedRedirects);
    this.tx = tx;
    this.credentials = credentials;
  }

  public LoginProvider provider() {
    return oidc.provider();
  }

  public boolean enabled() {
    return oidc.enabled();
  }

  /**
   * Records state, nonce and PKCE verifier and returns where to send the browser. The provider is
   * contacted (discovery) before, and the state saved in a short transaction after, never inside
   * one.
   */
  public AuthorizationStart start(Site site, URI redirectUri, Optional<UUID> guestId) {
    return begin(site, redirectUri, guestId.orElse(null), null);
  }

  /** Like {@link #start} for a logged-in account that adds this provider as a way in. */
  public AuthorizationStart startLink(Site site, URI redirectUri, UUID accountId) {
    return begin(site, redirectUri, null, accountId);
  }

  private AuthorizationStart begin(Site site, URI redirectUri, UUID guestId, UUID linkAccountId) {
    requireEnabled();
    if (redirectUri == null
        || !allowedRedirects.getOrDefault(site, Set.of()).contains(redirectUri)) {
      throw new InvalidRedirectUriException();
    }
    Instant now = clock.instant();
    String state = Pkce.randomValue(random);
    String nonce = Pkce.randomValue(random);
    String verifier = Pkce.randomValue(random);
    URI url = oidc.authorizationUri(state, nonce, Pkce.challenge(verifier), redirectUri);
    PendingOidcLogin pending =
        new PendingOidcLogin(
            state,
            nonce,
            verifier,
            redirectUri,
            guestId,
            now.plus(STATE_TTL),
            oidc.provider(),
            site,
            linkAccountId);
    tx.executeWithoutResult(status -> logins.save(pending));
    return new AuthorizationStart(url, state);
  }

  /**
   * Completes the login in three steps, none holding a transaction across the provider call: (1)
   * consume the state in its own committed transaction, so it is burned whatever happens next; (2)
   * exchange the code and validate the answer with no transaction; (3) find, create or link the
   * account and issue the session in one short transaction.
   */
  public LoginResult callback(
      String code, String state, Function<Site, Optional<UUID>> guestForSite) {
    requireEnabled();
    Instant now = clock.instant();
    PendingOidcLogin login = consume(state, now);
    if (login.linkAccountId() != null) {
      throw new UnauthenticatedException(); // a link state never logs in
    }
    IdTokenClaims claims = verifiedClaims(code, login);
    Optional<UUID> guestId = guestForSite.apply(login.site());
    try {
      return tx.execute(status -> signIn(claims, login, guestId, now));
    } catch (AccountConflictException first) {
      // A concurrent first login for the same subject won; look it up again, once.
      try {
        return tx.execute(status -> signIn(claims, login, guestId, now));
      } catch (AccountConflictException second) {
        throw new UnauthenticatedException();
      }
    }
  }

  /**
   * Completes a link started by {@link #startLink}: only for the same account. The identity must
   * not belong to another account (never taken over) and the account must not have one of this
   * provider already.
   */
  public void completeLink(String code, String state, UUID accountId) {
    requireEnabled();
    Instant now = clock.instant();
    PendingOidcLogin login = consume(state, now);
    if (!accountId.equals(login.linkAccountId())
        || accounts.siteOf(accountId).filter(login.site()::equals).isEmpty()) {
      throw new UnauthenticatedException();
    }
    IdTokenClaims claims = verifiedClaims(code, login);
    try {
      tx.executeWithoutResult(status -> link(login.site(), accountId, claims.subject(), now));
    } catch (AccountConflictException e) {
      throw new LoginMethodConflictException(Reason.IDENTITY_IN_USE);
    }
  }

  /** Removes this provider from the account, unless it is the last way in. */
  public void unlink(UUID accountId) {
    tx.executeWithoutResult(
        status -> {
          boolean hasPassword = credentials.findByAccount(accountId).isPresent();
          long others =
              accounts.identities(accountId).stream()
                  .filter(i -> i.provider() != oidc.provider())
                  .count();
          if (!hasPassword && others == 0) {
            throw new LoginMethodConflictException(Reason.LAST_LOGIN_METHOD);
          }
          accounts.unlinkIdentity(accountId, oidc.provider());
        });
  }

  private void link(Site site, UUID accountId, String subject, Instant now) {
    Optional<UUID> owner = accounts.findByIdentity(site, oidc.provider(), subject);
    if (owner.isPresent()) {
      if (owner.get().equals(accountId)) {
        return; // already linked to this very account
      }
      throw new LoginMethodConflictException(Reason.IDENTITY_IN_USE);
    }
    if (!accounts.linkIdentity(accountId, oidc.provider(), subject, now)) {
      throw new LoginMethodConflictException(Reason.PROVIDER_ALREADY_LINKED);
    }
  }

  private PendingOidcLogin consume(String state, Instant now) {
    return tx.execute(status -> logins.consume(oidc.provider(), state, now))
        .orElseThrow(UnauthenticatedException::new);
  }

  private IdTokenClaims verifiedClaims(String code, PendingOidcLogin login) {
    IdTokenClaims claims = oidc.exchange(code, login.codeVerifier(), login.redirectUri());
    if (oidc.matchesAccountsByEmail()
        && (!sameSecret(login.nonce(), claims.nonce())
            || !claims.emailVerified()
            || claims.email() == null)) {
      throw new UnauthenticatedException();
    }
    return claims;
  }

  private LoginResult signIn(
      IdTokenClaims claims, PendingOidcLogin login, Optional<UUID> guestId, Instant now) {
    UUID accountId;
    boolean created = false;
    Site site = login.site();
    Optional<UUID> bySubject = accounts.findByIdentity(site, oidc.provider(), claims.subject());
    if (bySubject.isPresent()) {
      accountId = bySubject.get();
    } else if (oidc.matchesAccountsByEmail()) {
      AccountRepositoryPort.Upserted upserted = accounts.upsert(site, claims.email(), now);
      if (!accounts.linkIdentity(upserted.id(), oidc.provider(), claims.subject(), now)) {
        // The email's account already belongs to another identity of this provider: never take
        // it over.
        throw new UnauthenticatedException();
      }
      accountId = upserted.id();
      created = upserted.created();
    } else {
      // Never matched by email (decision 5): a new account, which keeps the email only if free.
      accountId =
          accounts.create(
              site, claims.emailVerified() ? claims.email() : null, displayName(claims), now);
      if (!accounts.linkIdentity(accountId, oidc.provider(), claims.subject(), now)) {
        throw new AccountConflictException();
      }
      created = true;
    }
    if (created) {
      grants.signupBonus(accountId);
    }
    // Only the provider's display name is kept (to prefill Họ tên), and never over the user's own.
    String name = displayName(claims);
    if (name != null) {
      accounts.setDisplayNameIfAbsent(accountId, name);
    }
    Optional<UUID> guest = guestId.or(() -> Optional.ofNullable(login.guestId()));
    guest.ifPresent(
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
    return new LoginResult(session, created);
  }

  private static String displayName(IdTokenClaims claims) {
    return DisplayName.fromProvider(claims.displayName()).orElse(null);
  }

  private void requireEnabled() {
    if (!oidc.enabled()) {
      throw OidcUnavailableException.notConfigured(oidc.provider());
    }
  }

  private static boolean sameSecret(String expected, String presented) {
    return presented != null
        && MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8), presented.getBytes(StandardCharsets.UTF_8));
  }
}
