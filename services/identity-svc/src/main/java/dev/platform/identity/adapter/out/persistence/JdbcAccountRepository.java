package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.AccountConflictException;
import dev.platform.identity.application.AccountRepositoryPort;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.Site;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Every lookup by email or by external identity is scoped to one site. */
public class JdbcAccountRepository implements AccountRepositoryPort {

  private final JdbcClient jdbc;

  public JdbcAccountRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Upserted upsert(Site site, Email email, Instant now) {
    Optional<UUID> inserted =
        jdbc.sql(
                "insert into account (id, site, email, created_at)"
                    + " values (:id, :site, :email, :now)"
                    + " on conflict (site, email) do nothing returning id")
            .param("id", UUID.randomUUID())
            .param("site", site.key())
            .param("email", email.value())
            .param("now", Timestamps.toDb(now))
            .query(UUID.class)
            .optional();
    if (inserted.isPresent()) {
      return new Upserted(inserted.get(), true);
    }
    UUID existing =
        jdbc.sql("select id from account where site = :site and email = :email")
            .param("site", site.key())
            .param("email", email.value())
            .query(UUID.class)
            .single();
    return new Upserted(existing, false);
  }

  @Override
  public UUID create(Site site, Email email, String displayName, Instant now) {
    UUID id = UUID.randomUUID();
    // An email another account of the site holds is not stored (on conflict: retry without it).
    if (email == null || !insert(id, site, email.value(), displayName, now)) {
      insert(id, site, null, displayName, now);
    }
    return id;
  }

  private boolean insert(UUID id, Site site, String email, String displayName, Instant now) {
    return jdbc.sql(
                "insert into account (id, site, email, display_name, created_at)"
                    + " values (:id, :site, :email, :name, :now)"
                    + " on conflict (site, email) do nothing")
            .param("id", id)
            .param("site", site.key())
            .param("email", email, java.sql.Types.VARCHAR)
            .param("name", displayName, java.sql.Types.VARCHAR)
            .param("now", Timestamps.toDb(now))
            .update()
        == 1;
  }

  @Override
  public Optional<Site> siteOf(UUID accountId) {
    return jdbc.sql("select site from account where id = :id")
        .param("id", accountId)
        .query(String.class)
        .optional()
        .map(key -> Site.parse(key).orElseThrow());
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
  public Optional<UUID> findByEmail(Site site, Email email) {
    return jdbc.sql("select id from account where site = :site and email = :email")
        .param("site", site.key())
        .param("email", email.value())
        .query(UUID.class)
        .optional();
  }

  @Override
  public boolean setEmail(UUID accountId, Email email) {
    try {
      return jdbc.sql(
                  "update account a set email = :email where a.id = :id"
                      + " and not exists (select 1 from account o"
                      + "   where o.site = a.site and o.email = :email and o.id <> a.id)")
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
  public Optional<UUID> findByIdentity(Site site, LoginProvider provider, String subject) {
    return jdbc.sql(
            "select account_id from account_identity"
                + " where site = :site and provider = :p and subject = :s")
        .param("site", site.key())
        .param("p", provider.id())
        .param("s", subject)
        .query(UUID.class)
        .optional();
  }

  @Override
  public boolean linkIdentity(UUID accountId, LoginProvider provider, String subject, Instant now) {
    try {
      return jdbc.sql(
                  "insert into account_identity (site, provider, subject, account_id, created_at)"
                      + " select a.site, :p, :s, a.id, :now from account a where a.id = :id"
                      + " and not exists (select 1 from account_identity"
                      + "   where account_id = :id and provider = :p)"
                      + " and not exists (select 1 from account_identity i"
                      + "   where i.site = a.site and i.provider = :p and i.subject = :s)")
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
