package dev.platform.reading.tuvi.adapter.out.knowledge;

import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcKnowledgeRepository implements KnowledgePort {

  /**
   * Knowledge school: one shared corpus for every chart school (VN and CN). The doctrine is about
   * star meanings, not placement rules, so it does not vary with the chart school.
   */
  static final String SCHOOL = "iztro-default";

  private final JdbcTemplate jdbc;
  private final boolean serveDrafts;

  /**
   * {@code serveDrafts} ({@code KNOWLEDGE_SERVE_DRAFTS}, default false): also serve {@code draft}
   * records, so the owner can read new texts in the local preview before approving them. Never set
   * in a k8s overlay.
   */
  public JdbcKnowledgeRepository(
      JdbcTemplate jdbc, @Value("${knowledge.serve-drafts:false}") boolean serveDrafts) {
    this.jdbc = jdbc;
    this.serveDrafts = serveDrafts;
  }

  @Override
  public Optional<String> find(KnowledgeKey key, String lang) {
    return jdbc
        .queryForList(
            "select content from knowledge"
                + " where key = ? and school = ? and lang = ?"
                + " and (status = 'approved' or (? and status = 'draft'))",
            String.class,
            key.value(),
            SCHOOL,
            lang,
            serveDrafts)
        .stream()
        .findFirst();
  }

  @Override
  public long version() {
    return jdbc.queryForObject("select version from knowledge_meta where id = 1", Long.class);
  }
}
