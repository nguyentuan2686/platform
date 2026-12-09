package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.AdminUsePort;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Table admin_use. Runs inside the use case's transaction. */
public class JdbcAdminUseRepository implements AdminUsePort {

  private final JdbcClient jdbc;

  public JdbcAdminUseRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<Use> find(UUID readingId) {
    return jdbc.sql(
            "select account_id, reading_id, refunded_at from admin_use where reading_id = :id")
        .param("id", readingId)
        .query(
            (rs, i) -> {
              OffsetDateTime refunded = rs.getObject("refunded_at", OffsetDateTime.class);
              return new Use(
                  rs.getObject("account_id", UUID.class),
                  rs.getObject("reading_id", UUID.class),
                  refunded == null ? null : refunded.toInstant());
            })
        .optional();
  }

  @Override
  public int countSince(UUID accountId, Instant since) {
    return jdbc.sql(
            "select count(*) from admin_use where account_id = :id and created_at >= :since")
        .param("id", accountId)
        .param("since", Timestamps.toDb(since))
        .query(Integer.class)
        .single();
  }

  @Override
  public boolean record(UUID accountId, UUID readingId, String topic, Instant at) {
    return jdbc.sql(
                "insert into admin_use (reading_id, account_id, topic, created_at)"
                    + " values (:reading, :account, :topic, :at)"
                    + " on conflict (reading_id) do nothing")
            .param("reading", readingId)
            .param("account", accountId)
            .param("topic", topic)
            .param("at", Timestamps.toDb(at))
            .update()
        == 1;
  }

  @Override
  public void markRefunded(UUID readingId, Instant at) {
    jdbc.sql(
            "update admin_use set refunded_at = :at"
                + " where reading_id = :id and refunded_at is null")
        .param("id", readingId)
        .param("at", Timestamps.toDb(at))
        .update();
  }
}
