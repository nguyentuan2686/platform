package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.AccountConflictException;
import dev.platform.identity.application.AccountRepositoryPort;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.LoginProvider;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcAccountRepository implements AccountRepositoryPort {

  private final JdbcClient jdbc;

  public JdbcAccountRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  // "on conflict" names no target on purpose: F2.2a (V8) replaces the email unique key with
  // (site, email). This build must keep working while V8 runs and after a rollback to it.
  public Upserted upsert(Email email, Instant now) {
    Optional<UUID> inserted =
        jdbc.sql(
                "insert into account (id, email, created_at) values (:id, :email, :now)"
                    + " on conflict do nothing returning id")
            .param("id", UUID.randomUUID())
            .param("email", email.value())
            .param("now", Timestamps.toDb(now))
            .query(UUID.class)
            .optional();
    if (inserted.isPresent()) {
      return new Upserted(inserted.get(), true);
    }
    UUID existing =
        jdbc.sql("select id from account where email = :email")
            .param("email", email.value())
            .query(UUID.class)
            .single();
    return new Upserted(existing, false);
  }

  @Override
  public UUID create(Email email, String displayName, Instant now) {
    UUID id = UUID.randomUUID();
    // An email another account holds is not stored (on conflict: retry without it).
    if (email == null || !insert(id, email.value(), displayName, now)) {
      insert(id, null, displayName, now);
    }
    return id;
  }

  private boolean insert(UUID id, String email, String displayName, Instant now) {
    return jdbc.sql(
                "insert into account (id, email, display_name, created_at)"
                    + " values (:id, :email, :name, :now) on conflict do nothing")
            .param("id", id)
            .param("email", email, java.sql.Types.VARCHAR)
            .param("name", displayName, java.sql.Types.VARCHAR)
            .param("now", Timestamps.toDb(now))
            .update()
        == 1;
  }

  @Override
  public Optional<Email> findEmail(UUID accountId) {
    return jdbc.sql("select email from account where id = :id and email is not null")
        .param("id", accountId)
        .query(String.class)
        .optional()
        .map(Email::new);
  }

  @Override
  public Optional<String> findDisplayName(UUID accountId) {
    return jdbc.sql("select display_name from account where id = :id and display_name is not null")
        .param("id", accountId)
        .query(String.class)
        .optional();
  }

  @Override
  public void setDisplayName(UUID accountId, String displayName) {
    jdbc.sql("update account set display_name = :name where id = :id")
        .param("name", displayName, java.sql.Types.VARCHAR)
        .param("id", accountId)
        .update();
  }

  @Override
  public void setDisplayNameIfAbsent(UUID accountId, String displayName) {
    jdbc.sql("update account set display_name = :name where id = :id and display_name is null")
        .param("name", displayName, java.sql.Types.VARCHAR)
        .param("id", accountId)
        .update();
  }

  @Override
  public Optional<UUID> findByEmail(Email email) {
    return jdbc.sql("select id from account where email = :email")
        .param("email", email.value())
        .query(UUID.class)
        .optional();
  }

  @Override
  public boolean setEmail(UUID accountId, Email email) {
    try {
      return jdbc.sql(
                  "update account set email = :email where id = :id"
                      + " and not exists (select 1 from account where email = :email and id <> :id)")
              .param("email", email.value())
              .param("id", accountId)
              .update()
          == 1;
    } catch (DuplicateKeyException e) {
      // catch-ok: expected race; a concurrent verification took the address first (not taken over)
      return false;
    }
  }

  @Override
  public Optional<UUID> findByIdentity(LoginProvider provider, String subject) {
    return jdbc.sql("select account_id from account_identity where provider = :p and subject = :s")
        .param("p", provider.id())
        .param("s", subject)
        .query(UUID.class)
        .optional();
  }

  @Override
  public boolean linkIdentity(UUID accountId, LoginProvider provider, String subject, Instant now) {
    try {
      return jdbc.sql(
                  "insert into account_identity (provider, subject, account_id, created_at)"
                      + " select :p, :s, :id, :now"
                      + " where not exists (select 1 from account_identity"
                      + "   where account_id = :id and provider = :p)"
                      + " and not exists (select 1 from account_identity"
                      + "   where provider = :p and subject = :s)")
              .param("p", provider.id())
              .param("s", subject)
              .param("id", accountId)
              .param("now", Timestamps.toDb(now))
              .update()
          == 1;
    } catch (DuplicateKeyException e) {
      // A concurrent login linked the same subject between our check and our insert.
      throw new AccountConflictException();
    }
  }

  @Override
  public boolean unlinkIdentity(UUID accountId, LoginProvider provider) {
    return jdbc.sql("delete from account_identity where account_id = :id and provider = :p")
            .param("id", accountId)
            .param("p", provider.id())
            .update()
        > 0;
  }

  @Override
  public List<LinkedIdentity> identities(UUID accountId) {
    return jdbc.sql(
            "select provider, created_at from account_identity where account_id = :id"
                + " order by provider")
        .param("id", accountId)
        .query(
            (rs, i) ->
                new LinkedIdentity(
                    LoginProvider.of(rs.getString("provider")).orElseThrow(),
                    Timestamps.read(rs, "created_at")))
        .list();
  }
}
