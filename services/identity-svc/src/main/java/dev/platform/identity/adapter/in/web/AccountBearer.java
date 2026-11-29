package dev.platform.identity.adapter.in.web;

import dev.platform.identity.application.ForbiddenException;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.SessionToken;
import dev.platform.identity.domain.Subject;
import java.util.UUID;

/** The account behind a required bearer: 401 without a session, 403 for a guest. */
record AccountBearer(UUID accountId, byte[] tokenSha256) {

  static AccountBearer require(SessionUseCase sessions, String authorization) {
    String token = Bearer.require(authorization);
    if (!(sessions.resolve(token) instanceof Subject.Account account)) {
      throw new ForbiddenException();
    }
    return new AccountBearer(account.id(), SessionToken.sha256(token));
  }

  @Override
  public String toString() {
    return "AccountBearer[redacted]";
  }
}
