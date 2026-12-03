package dev.platform.reading.tuvi.adapter.out.knowledge;

import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** The same doctrine corpus is used for both Vietnamese and Chinese chart schools. */
@Repository
public class JdbcKnowledgeRepository implements KnowledgePort {

  static final String SCHOOL = "iztro-default";

  private final dev.platform.reading.core.adapter.out.knowledge.JdbcKnowledgeRepository delegate;

  public JdbcKnowledgeRepository(
      JdbcTemplate jdbc, @Value("${knowledge.serve-drafts:false}") boolean serveDrafts) {
    delegate =
        new dev.platform.reading.core.adapter.out.knowledge.JdbcKnowledgeRepository(
            jdbc, SCHOOL, serveDrafts);
  }

  @Override
  public Optional<String> find(KnowledgeKey key, String lang) {
    return delegate.find(key.value(), lang);
  }

  @Override
  public long version() {
    return delegate.version();
  }
}
