package dev.platform.reading.core.adapter.out.knowledge;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** Servable = approved, plus draft when {@code serveDrafts}; never hidden. */
final class JdbcKnowledgeSource implements KnowledgeSource {

  private static final String SERVABLE = "(status = 'approved' or (? and status = 'draft'))";

  private final JdbcTemplate jdbc;
  private final String school;
  private final boolean serveDrafts;

  JdbcKnowledgeSource(JdbcTemplate jdbc, String school, boolean serveDrafts) {
    this.jdbc = jdbc;
    this.school = school;
    this.serveDrafts = serveDrafts;
  }

  @Override
  public long version() {
    return jdbc.queryForObject("select version from knowledge_meta where id = 1", Long.class);
  }

  @Override
  public Map<Lookup, String> loadAll() {
    Map<Lookup, String> all = new HashMap<>();
    jdbc.query(
        "select key, lang, content from knowledge where school = ? and " + SERVABLE,
        rs -> {
          all.put(new Lookup(rs.getString("key"), rs.getString("lang")), rs.getString("content"));
        },
        school,
        serveDrafts);
    return all;
  }

  @Override
  public Optional<String> find(String key, String lang) {
    return jdbc
        .queryForList(
            "select content from knowledge where key = ? and school = ? and lang = ? and "
                + SERVABLE,
            String.class,
            key,
            school,
            lang,
            serveDrafts)
        .stream()
        .findFirst();
  }
}
