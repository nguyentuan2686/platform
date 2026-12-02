package dev.platform.identity.application;

import dev.platform.identity.domain.DisplayName;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.SessionToken;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

public class SessionUseCase {

  private final SessionRepositoryPort sessions;
  private final AccountRepositoryPort accounts;
  private final Clock clock;
  private final CredentialRepositoryPort credentials;

  public SessionUseCase(
      SessionRepositoryPort sessions,
      AccountRepositoryPort accounts,
      Clock clock,
      CredentialRepositoryPort credentials) {
    this.sessions = sessions;
    this.accounts = accounts;
    this.clock = clock;
    this.credentials = credentials;
  }

  /**
   * The subject behind a bearer token on this site; throws when it is missing, unknown, expired,
   * revoked or issued for the other site (the same failure as an unknown token).
   */
  public Subject resolve(String bearer, Site site) {
    SessionToken token = SessionToken.parse(bearer).orElseThrow(UnauthenticatedException::new);
    return sessions
        .findActive(token.sha256(), site, clock.instant())
        .orElseThrow(UnauthenticatedException::new);
  }

  public void revoke(String bearer) {
    SessionToken.parse(bearer).ifPresent(t -> sessions.revoke(t.sha256(), clock.instant()));
  }

  public Optional<Email> accountEmail(UUID accountId) {
    return accounts.findEmail(accountId);
  }

  /** The account's display name (from a provider or typed), if any. */
  public Optional<String> accountDisplayName(UUID accountId) {
    return accounts.findDisplayName(accountId);
  }

  /**
   * The login name of an account that has a password (the header shows it when there is no display
   * name).
   */
  public Optional<String> accountUsername(UUID accountId) {
    return credentials.findByAccount(accountId).map(c -> c.username().value());
  }

  /** Sets (or, when blank, clears) the display name the user typed. */
  public void updateDisplayName(UUID accountId, String typed) {
    accounts.setDisplayName(accountId, DisplayName.typed(typed).orElse(null));
  }
}
