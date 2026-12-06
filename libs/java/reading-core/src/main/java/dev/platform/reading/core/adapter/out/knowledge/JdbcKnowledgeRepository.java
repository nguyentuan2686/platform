package dev.platform.reading.core.adapter.out.knowledge;

import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcKnowledgeRepository {

  private final JdbcTemplate jdbc;
  private final String school;
  private final boolean serveDrafts;

  /**
   * {@code serveDrafts} ({@code KNOWLEDGE_SERVE_DRAFTS}, default false): also serve {@code draft}
   * records, so the owner can read new texts in the local preview before approving them. Never set
   * in a k8s overlay.
   */
  public JdbcKnowledgeRepository(JdbcTemplate jdbc, String school, boolean serveDrafts) {
    this.jdbc = jdbc;
    this.school = school;
    this.serveDrafts = serveDrafts;
  }

  public Optional<String> find(String key, String lang) {
    return jdbc
        .queryForList(
            "select content from knowledge"
                + " where key = ? and school = ? and lang = ?"
                + " and (status = 'approved' or (? and status = 'draft'))",
            String.class,
            key,
            school,
            lang,
            serveDrafts)
        .stream()
        .findFirst();
  }

  public long version() {
    return jdbc.queryForObject("select version from knowledge_meta where id = 1", Long.class);
  }
}
