package dev.platform.identity.application;

import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import java.util.UUID;

/**
 * Where to reach an account, for other services (notifications): its verified email, and only when
 * the account belongs to the asking site. A pending, missing or other-site answer is the same
 * {@link AccountNotFoundException}, so a caller cannot probe accounts of another site.
 */
public final class AccountContactUseCase {

  private final AccountRepositoryPort accounts;

  public AccountContactUseCase(AccountRepositoryPort accounts) {
    this.accounts = accounts;
  }

  public Email verifiedEmail(UUID accountId, Site site) {
    if (accounts.siteOf(accountId).filter(site::equals).isEmpty()) {
      throw new AccountNotFoundException();
    }
    return accounts.findEmail(accountId).orElseThrow(AccountNotFoundException::new);
  }
}
