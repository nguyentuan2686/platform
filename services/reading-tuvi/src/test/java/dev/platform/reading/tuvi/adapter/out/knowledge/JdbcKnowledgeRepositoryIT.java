package dev.platform.reading.tuvi.adapter.out.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.nio.file.Files;
import java.nio.file.Path;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Drafted texts are served only where the preview switch is on (spec qa-yearly-verdict §7). */
class JdbcKnowledgeRepositoryIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static JdbcTemplate jdbc;

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
    jdbc = new JdbcTemplate(ds);
  }

  @BeforeEach
  void clean() {
    jdbc.update("delete from knowledge");
    insert("tuvi:star=HongLoan", "nháp", "draft");
    insert("tuvi:star=TuVi", "đã duyệt", "approved");
    insert("tuvi:star=ThienHy", "ẩn", "hidden");
  }

  static void insert(String key, String content, String status) {
    jdbc.update(
        "insert into knowledge (key, school, lang, content, source_ref, status, version,"
            + " content_sha256) values (?, ?, 'vi', ?, 'x', ?, 1, 'h')",
        key,
        JdbcKnowledgeRepository.SCHOOL,
        content,
        status);
  }

  @Test
  void by_default_only_approved_records_are_served() {
    JdbcKnowledgeRepository repo = new JdbcKnowledgeRepository(jdbc, false);
    assertThat(repo.find(new KnowledgeKey("tuvi:star=TuVi"), "vi")).contains("đã duyệt");
    assertThat(repo.find(new KnowledgeKey("tuvi:star=HongLoan"), "vi")).isEmpty();
    assertThat(repo.find(new KnowledgeKey("tuvi:star=ThienHy"), "vi")).isEmpty();
  }

  @Test
  void the_preview_switch_also_serves_drafts_never_hidden_records() {
    JdbcKnowledgeRepository repo = new JdbcKnowledgeRepository(jdbc, true);
    assertThat(repo.find(new KnowledgeKey("tuvi:star=HongLoan"), "vi")).contains("nháp");
    assertThat(repo.find(new KnowledgeKey("tuvi:star=TuVi"), "vi")).contains("đã duyệt");
    assertThat(repo.find(new KnowledgeKey("tuvi:star=ThienHy"), "vi")).isEmpty();
  }

  @Test
  void the_switch_is_off_unless_set_and_no_deploy_overlay_sets_it() throws Exception {
    String yml = Files.readString(Path.of("src/main/resources/application.yml"));
    assertThat(yml).contains("serve-drafts: ${KNOWLEDGE_SERVE_DRAFTS:false}");
    try (var files = Files.walk(Path.of("..", "..", "deploy", "k8s"))) {
      assertThat(
              files
                  .filter(Files::isRegularFile)
                  .filter(
                      f -> {
                        try {
                          return Files.readString(f).contains("KNOWLEDGE_SERVE_DRAFTS");
                        } catch (java.io.IOException e) {
                          throw new java.io.UncheckedIOException(e);
                        }
                      })
                  .toList())
          .as("k8s files that turn on draft knowledge")
          .isEmpty();
    }
  }
}
