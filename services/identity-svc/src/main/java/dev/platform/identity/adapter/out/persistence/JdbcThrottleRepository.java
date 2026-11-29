package dev.platform.identity.adapter.out.persistence;

import dev.platform.identity.application.ThrottleRepositoryPort;
import dev.platform.identity.domain.ClientKey;
import dev.platform.identity.domain.ThrottleScope;
import dev.platform.identity.domain.ThrottleState;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.function.UnaryOperator;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcThrottleRepository implements ThrottleRepositoryPort {

  private final JdbcClient jdbc;

  public JdbcThrottleRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public ThrottleState read(ThrottleScope scope, ClientKey key) {
    return jdbc.sql(
            "select failures, locked_until, updated_at from auth_throttle"
                + " where scope = :s and key = :k")
        .param("s", scope.id())
        .param("k", key.value())
        .query((rs, i) -> map(rs))
        .optional()
        .orElse(ThrottleState.NONE);
  }

  /** Must run inside a transaction: the row lock holds until it ends. */
  @Override
  public ThrottleState update(
      ThrottleScope scope, ClientKey key, UnaryOperator<ThrottleState> change) {
    jdbc.sql(
            "insert into auth_throttle (scope, key, failures, updated_at)"
                + " values (:s, :k, 0, now()) on conflict do nothing")
        .param("s", scope.id())
        .param("k", key.value())
        .update();
    ThrottleState current =
        jdbc.sql(
                "select failures, locked_until, updated_at from auth_throttle"
                    + " where scope = :s and key = :k for update")
            .param("s", scope.id())
            .param("k", key.value())
            .query((rs, i) -> map(rs))
            .single();
    ThrottleState next = change.apply(current);
    jdbc.sql(
            "update auth_throttle set failures = :f, locked_until = :l, updated_at = :u"
                + " where scope = :s and key = :k")
        .param("f", next.failures())
        .param(
            "l",
            next.lockedUntil() == null ? null : Timestamps.toDb(next.lockedUntil()),
            java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
        .param("u", Timestamps.toDb(next.updatedAt()))
        .param("s", scope.id())
        .param("k", key.value())
        .update();
    return next;
  }

  @Override
  public void clear(ThrottleScope scope, ClientKey key) {
    jdbc.sql("delete from auth_throttle where scope = :s and key = :k")
        .param("s", scope.id())
        .param("k", key.value())
        .update();
  }

  private static ThrottleState map(ResultSet rs) throws SQLException {
    OffsetDateTime locked = rs.getObject("locked_until", OffsetDateTime.class);
    OffsetDateTime updated = rs.getObject("updated_at", OffsetDateTime.class);
    return new ThrottleState(
        rs.getInt("failures"),
        locked == null ? null : locked.toInstant(),
        updated == null ? null : updated.toInstant());
  }
}
