package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.RelativeRepositoryPort;
import dev.platform.identity.application.StoredRelative;
import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.Relation;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcRelativeRepository implements RelativeRepositoryPort {

  private static final String COLUMNS =
      "select id, relation, label, birth_enc, key_id, calendar, birth_locked_at is not null"
          + " as locked from relative_profile";

  private final JdbcClient jdbc;

  public JdbcRelativeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private static StoredRelative row(ResultSet rs, int i) throws SQLException {
    return new StoredRelative(
        rs.getObject("id", UUID.class),
        Relation.fromWire(rs.getString("relation")),
        rs.getString("label"),
        rs.getBytes("birth_enc"),
        rs.getInt("key_id"),
        Calendar.valueOf(rs.getString("calendar")),
        rs.getBoolean("locked"));
  }

  @Override
  public List<StoredRelative> list(UUID accountId) {
    return jdbc.sql(COLUMNS + " where account_id = :account order by created_at, id")
        .param("account", accountId)
        .query(JdbcRelativeRepository::row)
        .list();
  }

  @Override
  public Optional<StoredRelative> find(UUID accountId, UUID id) {
    return jdbc.sql(COLUMNS + " where id = :id and account_id = :account")
        .param("id", id)
        .param("account", accountId)
        .query(JdbcRelativeRepository::row)
        .optional();
  }

  @Override
  public int count(UUID accountId) {
    return jdbc.sql("select count(*) from relative_profile where account_id = :account")
        .param("account", accountId)
        .query(Integer.class)
        .single();
  }

  @Override
  public void insert(UUID accountId, StoredRelative relative, Instant now) {
    jdbc.sql(
            "insert into relative_profile (id, account_id, relation, label, birth_enc, key_id,"
                + " calendar, created_at, updated_at)"
                + " values (:id, :account, :relation, :label, :enc, :key, :calendar, :now, :now)")
        .param("id", relative.id())
        .param("account", accountId)
        .param("relation", relative.relation().wire())
        .param("label", relative.label())
        .param("enc", relative.birthEnc())
        .param("key", relative.keyId())
        .param("calendar", relative.calendar().name())
        .param("now", Timestamps.toDb(now))
        .update();
  }

  @Override
  public void update(UUID accountId, StoredRelative relative, Instant now) {
    jdbc.sql(
            "update relative_profile set relation = :relation, label = :label, birth_enc = :enc,"
                + " key_id = :key, calendar = :calendar, updated_at = :now"
                + " where id = :id and account_id = :account")
        .param("id", relative.id())
        .param("account", accountId)
        .param("relation", relative.relation().wire())
        .param("label", relative.label())
        .param("enc", relative.birthEnc())
        .param("key", relative.keyId())
        .param("calendar", relative.calendar().name())
        .param("now", Timestamps.toDb(now))
        .update();
  }

  @Override
  public void delete(UUID accountId, UUID id) {
    jdbc.sql("delete from relative_profile where id = :id and account_id = :account")
        .param("id", id)
        .param("account", accountId)
        .update();
  }

  @Override
  public void lockBirth(UUID accountId, UUID id, Instant now) {
    jdbc.sql(
            "update relative_profile set birth_locked_at = :now"
                + " where id = :id and account_id = :account and birth_locked_at is null")
        .param("id", id)
        .param("account", accountId)
        .param("now", Timestamps.toDb(now))
        .update();
  }
}
