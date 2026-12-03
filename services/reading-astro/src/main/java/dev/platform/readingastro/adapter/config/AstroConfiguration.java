package dev.platform.readingastro.adapter.config;

import dev.platform.reading.core.adapter.out.knowledge.JdbcKnowledgeRepository;
import dev.platform.reading.core.adapter.out.knowledge.JsonlKnowledgeImporter;
import dev.platform.reading.core.adapter.out.knowledge.KnowledgeImportRunner;
import dev.platform.readingastro.adapter.out.ReadingHttpSources;
import dev.platform.readingastro.application.ReadingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
class AstroConfiguration {
  @Bean
  ReadingHttpSources readingHttpSources(
      JsonMapper json,
      @Value("${identity-svc.url}") String identity,
      @Value("${astro-chart-svc.url}") String engine,
      @Value("${platform.internal-token}") String token) {
    if (token.isBlank()) {
      throw new IllegalStateException("INTERNAL_API_TOKEN is required for reading-astro");
    }
    return new ReadingHttpSources(json, identity, engine, token);
  }

  @Bean
  JsonlKnowledgeImporter knowledgeImporter(JdbcTemplate jdbc, PlatformTransactionManager tx) {
    return new JsonlKnowledgeImporter(new AstroKnowledgeKeyPolicy(), jdbc, tx);
  }

  @Bean
  KnowledgeImportRunner knowledgeImportRunner(
      JsonlKnowledgeImporter importer, @Value("${knowledge.dir}") String dir) {
    if (dir.isBlank()) {
      throw new IllegalStateException("KNOWLEDGE_DIR is required for reading-astro");
    }
    return new KnowledgeImportRunner(importer, dir);
  }

  @Bean
  ReadingService readingService(JdbcTemplate jdbc) {
    var repository = new JdbcKnowledgeRepository(jdbc, "tropical-v1", false);
    return new ReadingService(key -> repository.find(key, "vi"));
  }
}
