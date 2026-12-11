package dev.platform.findsvc.adapter.config;

import dev.platform.findsvc.adapter.out.catalog.DictionaryJson;
import dev.platform.findsvc.adapter.out.catalog.ProvinceCatalogJson;
import dev.platform.findsvc.adapter.out.identity.IdentityHttpClient;
import dev.platform.findsvc.adapter.out.persistence.JdbcProfileRepository;
import dev.platform.findsvc.application.DictionaryDocument;
import dev.platform.findsvc.application.InfoService;
import dev.platform.findsvc.application.ProfileService;
import dev.platform.findsvc.application.port.IdentityPort;
import dev.platform.findsvc.application.port.ProfileRepository;
import dev.platform.findsvc.domain.dictionary.Dictionary;
import dev.platform.findsvc.domain.place.ProvinceCatalog;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Wires the framework-free application services to their adapters. */
@Configuration(proxyBeanMethods = false)
public class FindSvcConfiguration {

  @Bean
  InfoService infoService(@Value("${spring.application.name}") String serviceName) {
    return new InfoService(serviceName);
  }

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  /** Salt for document-number hashes (later tasks); a blank value fails startup. */
  @Bean
  DocPepper docPepper(@Value("${find.doc-pepper:}") String pepper) {
    if (pepper.isBlank()) {
      throw new IllegalStateException("FIND_DOC_PEPPER must be set to a non-blank value");
    }
    return new DocPepper(pepper);
  }

  @Bean
  IdentityPort identityPort(
      JsonMapper json,
      @Value("${identity-svc.url:http://localhost:8084}") String identityUrl,
      @Value("${platform.internal-token:}") String internalToken,
      Clock clock) {
    return new IdentityHttpClient(json, identityUrl, internalToken, clock);
  }

  @Bean
  ProfileRepository profileRepository(JdbcTemplate jdbc) {
    return new JdbcProfileRepository(jdbc);
  }

  @Bean
  ProfileService profileService(ProfileRepository repository, Clock clock) {
    return new ProfileService(repository, clock);
  }

  @Bean
  ProvinceCatalog provinceCatalog(JsonMapper json) {
    return ProvinceCatalogJson.load(json);
  }

  @Bean
  DictionaryDocument dictionaryDocument(JsonMapper json) {
    return DictionaryJson.load(json);
  }

  @Bean
  Dictionary dictionary(DictionaryDocument loaded) {
    return loaded.dictionary();
  }

  /** Holder so the secret is a typed bean, never logged: toString hides the value. */
  public record DocPepper(String value) {
    @Override
    public String toString() {
      return "DocPepper[hidden]";
    }
  }
}
