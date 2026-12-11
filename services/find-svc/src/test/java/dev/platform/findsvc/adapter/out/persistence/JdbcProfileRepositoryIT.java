package dev.platform.findsvc.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.findsvc.domain.profile.FindProfile;
import dev.platform.findsvc.domain.profile.Gender;
import java.time.Instant;
import java.time.Year;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "find.doc-pepper=test-pepper")
class JdbcProfileRepositoryIT {

  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    POSTGRES.start();
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired JdbcProfileRepository repository;

  @Test
  void saves_updates_and_finds_a_profile_keeping_the_first_consent() {
    var id = UUID.randomUUID();
    var first = Instant.parse("2026-12-12T01:00:00Z");
    repository.save(FindProfile.create(id, Gender.MALE, 1990, first, Year.of(2026)));
    repository.save(
        FindProfile.create(
            id, Gender.OTHER, 1991, Instant.parse("2026-12-13T01:00:00Z"), Year.of(2026)));

    var found = repository.find(id).orElseThrow();

    assertThat(found.gender()).isEqualTo(Gender.OTHER);
    assertThat(found.birthYear()).isEqualTo(1991);
    assertThat(found.consentAt()).isEqualTo(first);
    assertThat(repository.find(UUID.randomUUID())).isEmpty();
  }
}
