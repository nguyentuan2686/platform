package dev.platform.identity.adapter.in.web;

import dev.platform.identity.application.ForbiddenException;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.SessionToken;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import java.util.UUID;

/** The account behind a required bearer: 401 without a session on the site, 403 for a guest. */
record AccountBearer(UUID accountId, byte[] tokenSha256) {

  static AccountBearer require(SessionUseCase sessions, String authorization, Site site) {
    String token = Bearer.require(authorization);
    if (!(sessions.resolve(token, site) instanceof Subject.Account account)) {
      throw new ForbiddenException();
    }
    return new AccountBearer(account.id(), SessionToken.sha256(token));
  }

  @Override
  public String toString() {
    return "AccountBearer[redacted]";
  }
}
