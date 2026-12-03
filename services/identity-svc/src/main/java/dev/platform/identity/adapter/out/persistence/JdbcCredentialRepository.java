package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.CredentialRepositoryPort;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Username;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcCredentialRepository implements CredentialRepositoryPort {

  private static final String COLUMNS =
      "account_id, site, username::text as username, password_hash, recovery_code_sha256, pending_email";

  private final JdbcClient jdbc;

  public JdbcCredentialRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<StoredCredential> findByUsername(Site site, Username username) {
    return jdbc.sql(
            "select " + COLUMNS + " from account_credential where site = :site and username = :u")
        .param("site", site.key())
        .param("u", username.value())
        .query((rs, i) -> map(rs))
        .optional();
  }

  @Override
  public Optional<StoredCredential> findByAccount(UUID accountId) {
    return jdbc.sql("select " + COLUMNS + " from account_credential where account_id = :id")
        .param("id", accountId)
        .query((rs, i) -> map(rs))
        .optional();
  }

  @Override
  public boolean insert(
      Site site,
      UUID accountId,
      Username username,
      String passwordHash,
      byte[] recoverySha256,
      Instant now) {
    return jdbc.sql(
                "insert into account_credential (account_id, site, username, password_hash,"
                    + " recovery_code_sha256, created_at, updated_at)"
                    + " values (:id, :site, :u, :h, :r, :now, :now) on conflict do nothing")
            .param("id", accountId)
            .param("site", site.key())
            .param("u", username.value())
            .param("h", passwordHash)
            .param("r", recoverySha256)
            .param("now", Timestamps.toDb(now))
            .update()
        == 1;
  }

  @Override
  public void updatePassword(UUID accountId, String passwordHash, Instant now) {
    jdbc.sql(
            "update account_credential set password_hash = :h, updated_at = :now"
                + " where account_id = :id")
        .param("h", passwordHash)
        .param("now", Timestamps.toDb(now))
        .param("id", accountId)
        .update();
  }

  @Override
  public void updateRecoveryCode(UUID accountId, byte[] recoverySha256, Instant now) {
    jdbc.sql(
            "update account_credential set recovery_code_sha256 = :r, updated_at = :now"
                + " where account_id = :id")
        .param("r", recoverySha256)
        .param("now", Timestamps.toDb(now))
        .param("id", accountId)
        .update();
  }

  @Override
  public void setPendingEmail(UUID accountId, Email email, Instant now) {
    jdbc.sql(
            "update account_credential set pending_email = :e, updated_at = :now"
                + " where account_id = :id")
        .param("e", email == null ? null : email.value(), java.sql.Types.VARCHAR)
        .param("now", Timestamps.toDb(now))
        .param("id", accountId)
        .update();
  }

  private static StoredCredential map(ResultSet rs) throws SQLException {
    String pending = rs.getString("pending_email");
    return new StoredCredential(
        rs.getObject("account_id", UUID.class),
        Site.parse(rs.getString("site")).orElseThrow(),
        new Username(rs.getString("username")),
        rs.getString("password_hash"),
        rs.getBytes("recovery_code_sha256"),
        pending == null ? null : new Email(pending));
  }
}
