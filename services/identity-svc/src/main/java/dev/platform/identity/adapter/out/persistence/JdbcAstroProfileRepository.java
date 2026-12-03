package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.AstroProfileRepositoryPort;
import dev.platform.identity.domain.Subject;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcAstroProfileRepository implements AstroProfileRepositoryPort {

  private final JdbcClient jdbc;

  public JdbcAstroProfileRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private static String column(Subject owner) {
    return owner instanceof Subject.Guest ? "guest_id" : "account_id";
  }

  @Override
  public Optional<Stored> find(Subject owner) {
    return jdbc.sql(
            "select id, label, birth_enc, key_id, house_system from astro_profile where "
                + column(owner)
                + " = :owner")
        .param("owner", owner.id())
        .query(
            (rs, index) ->
                new Stored(
                    rs.getObject("id", UUID.class),
                    rs.getString("label"),
                    rs.getBytes("birth_enc"),
                    rs.getInt("key_id"),
                    rs.getString("house_system")))
        .optional();
  }

  @Override
  public boolean insert(Subject owner, Stored profile, Instant now) {
    UUID guest = owner instanceof Subject.Guest g ? g.id() : null;
    UUID account = owner instanceof Subject.Account a ? a.id() : null;
    return jdbc.sql(
                "insert into astro_profile (id, guest_id, account_id, label, birth_enc, key_id,"
                    + " house_system, created_at, updated_at)"
                    + " values (:id, :guest, :account, :label, :enc, :key, :houseSystem, :now, :now)"
                    + " on conflict do nothing")
            .param("id", profile.id())
            .param("guest", guest, Types.OTHER)
            .param("account", account, Types.OTHER)
            .param("label", profile.label())
            .param("enc", profile.birthEnc())
            .param("key", profile.keyId())
            .param("houseSystem", profile.houseSystem())
            .param("now", Timestamps.toDb(now))
            .update()
        == 1;
  }

  @Override
  public void update(Stored profile, Instant now) {
    jdbc.sql(
            "update astro_profile set label = :label, birth_enc = :enc, key_id = :key,"
                + " house_system = :houseSystem, updated_at = :now where id = :id")
        .param("id", profile.id())
        .param("label", profile.label())
        .param("enc", profile.birthEnc())
        .param("key", profile.keyId())
        .param("houseSystem", profile.houseSystem())
        .param("now", Timestamps.toDb(now))
        .update();
  }

  @Override
  public void delete(Subject owner) {
    jdbc.sql("delete from astro_profile where " + column(owner) + " = :owner")
        .param("owner", owner.id())
        .update();
  }

  @Override
  public void moveGuestProfile(UUID guestId, UUID accountId) {
    jdbc.sql(
            "update astro_profile set account_id = :account, guest_id = null where guest_id = :guest")
        .param("guest", guestId)
        .param("account", accountId)
        .update();
  }
}
