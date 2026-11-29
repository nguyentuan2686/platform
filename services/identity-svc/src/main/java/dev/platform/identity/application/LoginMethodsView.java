package dev.platform.identity.application;

import java.util.List;

/**
 * The ways into an account, for the account page. Emails are masked; nullable fields are absent.
 */
public record LoginMethodsView(
    String username,
    boolean hasPassword,
    String emailMasked,
    String pendingEmailMasked,
    List<AccountRepositoryPort.LinkedIdentity> identities,
    boolean hasRecoveryCode) {}
