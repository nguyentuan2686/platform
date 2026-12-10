package dev.platform.reading.core.adapter.out.knowledge;

import java.util.Map;
import java.util.Optional;

/**
 * The knowledge rows one repository may serve (one school, drafts or not). Each method is one SQL
 * statement, so the snapshot cache in {@link JdbcKnowledgeRepository} can be tested by counting
 * calls.
 */
interface KnowledgeSource {

  long version();

  /** Every servable record of the school, keyed by (key, lang). */
  Map<Lookup, String> loadAll();

  /** One servable record; the fallback when {@link #loadAll()} fails. */
  Optional<String> find(String key, String lang);

  record Lookup(String key, String lang) {}
}
