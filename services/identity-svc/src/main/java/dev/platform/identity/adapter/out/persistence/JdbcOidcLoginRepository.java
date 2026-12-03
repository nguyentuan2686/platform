package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.OidcLoginRepositoryPort;
import dev.platform.identity.application.PendingOidcLogin;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.Site;
import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcOidcLoginRepository implements OidcLoginRepositoryPort {

  private final JdbcClient jdbc;

  public JdbcOidcLoginRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void save(PendingOidcLogin login) {
    jdbc.sql(
            "insert into oidc_login (state, nonce, code_verifier, redirect_uri, guest_id,"
                + " expires_at, provider, site, link_account_id) values (:state, :nonce, :verifier,"
                + " :redirect, :guest, :expires, :provider, :site, :link)")
        .param("state", login.state())
        .param("nonce", login.nonce())
        .param("verifier", login.codeVerifier())
        .param("redirect", login.redirectUri().toString())
        .param("guest", login.guestId(), java.sql.Types.OTHER)
        .param("expires", Timestamps.toDb(login.expiresAt()))
        .param("provider", login.provider().id())
        .param("site", login.site().key())
        .param("link", login.linkAccountId(), java.sql.Types.OTHER)
        .update();
  }

  @Override
  public Optional<PendingOidcLogin> consume(LoginProvider provider, String state, Instant now) {
    return jdbc.sql(
            "update oidc_login set used_at = :now"
                + " where state = :state and provider = :provider and used_at is null"
                + " and expires_at > :now"
                + " returning nonce, code_verifier, redirect_uri, guest_id, expires_at,"
                + " site, link_account_id")
        .param("state", state)
        .param("provider", provider.id())
        .param("now", Timestamps.toDb(now))
        .query(
            (rs, i) ->
                new PendingOidcLogin(
                    state,
                    rs.getString("nonce"),
                    rs.getString("code_verifier"),
                    URI.create(rs.getString("redirect_uri")),
                    rs.getObject("guest_id", UUID.class),
                    Timestamps.read(rs, "expires_at"),
                    provider,
                    Site.parse(rs.getString("site")).orElseThrow(),
                    rs.getObject("link_account_id", UUID.class)))
        .optional();
  }
}
