package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.ConsumedMagicLink;
import dev.platform.identity.application.MagicLinkRepositoryPort;
import dev.platform.identity.application.PendingMagicLink;
import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcMagicLinkRepository implements MagicLinkRepositoryPort {

  private final JdbcClient jdbc;

  public JdbcMagicLinkRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void lock(Site site, Email email) {
    jdbc.sql(
            "select pg_advisory_xact_lock("
                + "hashtext(cast(:site as text) || ':' || cast(:email as text)))")
        .param("site", site.key())
        .param("email", email.value())
        .query()
        .singleRow();
  }

  @Override
  public void save(PendingMagicLink link) {
    jdbc.sql(
            "insert into magic_link"
                + " (id, site, email, token_sha256, guest_id, client_key, created_at, expires_at)"
                + " values (:id, :site, :email, :hash, :guest, :client, :created, :expires)")
        .param("id", link.id())
        .param("site", link.site().key())
        .param("email", link.email().value())
        .param("hash", link.tokenSha256())
        .param("guest", link.guestId(), java.sql.Types.OTHER)
        .param(
            "client", link.client() == null ? null : link.client().value(), java.sql.Types.VARCHAR)
        .param("created", Timestamps.toDb(link.createdAt()))
        .param("expires", Timestamps.toDb(link.expiresAt()))
        .update();
  }

  @Override
  public List<Instant> requestTimesSince(Site site, Email email, Instant since) {
    return jdbc.sql(
            "select created_at from magic_link"
                + " where site = :site and email = :email and created_at > :since")
        .param("site", site.key())
        .param("email", email.value())
        .param("since", Timestamps.toDb(since))
        .query((rs, i) -> Timestamps.read(rs, "created_at"))
        .list();
  }

  @Override
  public long countForClientSince(ClientKey client, Instant since) {
    return jdbc.sql(
            "select count(*) from magic_link where client_key = :client and created_at > :since")
        .param("client", client.value())
        .param("since", Timestamps.toDb(since))
        .query(Long.class)
        .single();
  }

  @Override
  public long countSince(Instant since) {
    return jdbc.sql("select count(*) from magic_link where created_at > :since")
        .param("since", Timestamps.toDb(since))
        .query(Long.class)
        .single();
  }

  @Override
  public Optional<ConsumedMagicLink> consume(byte[] tokenSha256, Site site, Instant now) {
    return jdbc.sql(
            "update magic_link set used_at = :now"
                + " where token_sha256 = :hash and site = :site"
                + " and used_at is null and expires_at > :now"
                + " returning email, guest_id")
        .param("hash", tokenSha256)
        .param("site", site.key())
        .param("now", Timestamps.toDb(now))
        .query(
            (rs, i) ->
                new ConsumedMagicLink(
                    new Email(rs.getString("email")), rs.getObject("guest_id", UUID.class)))
        .optional();
  }
}
