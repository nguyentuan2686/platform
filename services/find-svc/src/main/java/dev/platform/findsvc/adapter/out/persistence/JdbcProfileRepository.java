package dev.platform.findsvc.adapter.out.persistence;

import dev.platform.findsvc.application.port.ProfileRepository;
import dev.platform.findsvc.domain.profile.FindProfile;
import dev.platform.findsvc.domain.profile.Gender;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcProfileRepository implements ProfileRepository {

  private final JdbcTemplate jdbc;

  public JdbcProfileRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public Optional<FindProfile> find(UUID accountId) {
    return jdbc
        .query(
            "SELECT account_id, gender, birth_year, consent_at FROM find_profile WHERE account_id = ?",
            (rs, row) ->
                new FindProfile(
                    rs.getObject("account_id", UUID.class),
                    Gender.valueOf(rs.getString("gender")),
                    rs.getInt("birth_year"),
                    rs.getObject("consent_at", java.time.OffsetDateTime.class).toInstant()),
            accountId)
        .stream()
        .findFirst();
  }

  @Override
  public void save(FindProfile profile) {
    jdbc.update(
        "INSERT INTO find_profile (account_id, gender, birth_year, consent_at) VALUES (?, ?, ?, ?) "
            + "ON CONFLICT (account_id) DO UPDATE SET gender = EXCLUDED.gender, "
            + "birth_year = EXCLUDED.birth_year, updated_at = now()",
        profile.accountId(),
        profile.gender().name(),
        profile.birthYear(),
        Timestamp.from(profile.consentAt()));
  }
}
