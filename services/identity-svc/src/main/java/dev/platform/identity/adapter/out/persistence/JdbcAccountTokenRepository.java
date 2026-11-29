package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.AccountTokenRepositoryPort;
import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.Email;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcAccountTokenRepository implements AccountTokenRepositoryPort {

  private final JdbcClient jdbc;

  public JdbcAccountTokenRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void lock(UUID accountId) {
    jdbc.sql("select pg_advisory_xact_lock(hashtext(:k))")
        .param("k", "account_token:" + accountId)
        .query()
        .singleRow();
  }

  @Override
  public void save(PendingToken token) {
    jdbc.sql(
            "insert into account_token (token_sha256, account_id, purpose, email, client_key,"
                + " created_at, expires_at) values (:hash, :account, :purpose, :email, :client,"
                + " :created, :expires)")
        .param("hash", token.tokenSha256())
        .param("account", token.accountId())
        .param("purpose", token.purpose().id())
        .param(
            "email", token.email() == null ? null : token.email().value(), java.sql.Types.VARCHAR)
        .param(
            "client",
            token.client() == null ? null : token.client().value(),
            java.sql.Types.VARCHAR)
        .param("created", Timestamps.toDb(token.createdAt()))
        .param("expires", Timestamps.toDb(token.expiresAt()))
        .update();
  }

  @Override
  public List<Instant> requestTimesSince(UUID accountId, Instant since) {
    return jdbc.sql(
            "select created_at from account_token where account_id = :id and created_at > :since")
        .param("id", accountId)
        .param("since", Timestamps.toDb(since))
        .query((rs, i) -> Timestamps.read(rs, "created_at"))
        .list();
  }

  @Override
  public long countForClientSince(ClientKey client, Instant since) {
    return jdbc.sql(
            "select count(*) from account_token where client_key = :c and created_at > :since")
        .param("c", client.value())
        .param("since", Timestamps.toDb(since))
        .query(Long.class)
        .single();
  }

  @Override
  public long countSince(Instant since) {
    return jdbc.sql("select count(*) from account_token where created_at > :since")
        .param("since", Timestamps.toDb(since))
        .query(Long.class)
        .single();
  }

  @Override
  public Optional<Redeemable> find(byte[] tokenSha256, Purpose purpose, Instant now) {
    return jdbc.sql(
            "select account_id, email from account_token where token_sha256 = :hash"
                + " and purpose = :purpose and used_at is null and expires_at > :now")
        .param("hash", tokenSha256)
        .param("purpose", purpose.id())
        .param("now", Timestamps.toDb(now))
        .query(
            (rs, i) -> {
              String email = rs.getString("email");
              return new Redeemable(
                  rs.getObject("account_id", UUID.class), email == null ? null : new Email(email));
            })
        .optional();
  }

  @Override
  public boolean consume(byte[] tokenSha256, Purpose purpose, Instant now) {
    return jdbc.sql(
                "update account_token set used_at = :now where token_sha256 = :hash"
                    + " and purpose = :purpose and used_at is null and expires_at > :now")
            .param("hash", tokenSha256)
            .param("purpose", purpose.id())
            .param("now", Timestamps.toDb(now))
            .update()
        == 1;
  }
}
