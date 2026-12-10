package dev.platform.llm.adapter.config;

import dev.platform.llm.adapter.out.metrics.OtelLlmMetricsAdapter;
import dev.platform.llm.adapter.out.persistence.InMemoryLlmUsage;
import dev.platform.llm.adapter.out.persistence.JdbcLlmUsage;
import dev.platform.llm.application.LlmGateway;
import dev.platform.llm.application.LlmProviderPort;
import dev.platform.llm.application.LlmUsagePort;
import dev.platform.starter.telemetry.PlatformMeter;
import io.opentelemetry.api.OpenTelemetry;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * A ready {@link LlmGateway} from env vars alone: providers in {@code LLM_PROVIDERS} order, prices
 * and budgets, {@code LLM_RATE_LIMIT_BACKOFF}, the {@code llm.*} counters on {@link PlatformMeter}
 * and usage state in {@code llm_usage} / {@code llm_provider_state} (via the service's {@link
 * JdbcTemplate}; in memory, with a warning, when the service has no database).
 *
 * <p>Opt-in: active only with {@code platform.llm.enabled=true} (env {@code PLATFORM_LLM_ENABLED}),
 * so a service that only has llm-core on its classpath through another library builds no gateway.
 * Every bean backs off when the service defines its own; a {@link CustomLlmProvider} bean adds or
 * replaces a provider id.
 */
@AutoConfiguration(
    afterName = "org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration")
@ConditionalOnClass({
  RestClient.class,
  JsonMapper.class,
  OpenTelemetry.class,
  PlatformMeter.class,
  LoggerFactory.class
})
@ConditionalOnBooleanProperty(name = "platform.llm.enabled")
public class LlmAutoConfiguration {

  private static final Logger LOG = LoggerFactory.getLogger(LlmAutoConfiguration.class);

  /** Shared usage state when the service has a database (the tables are the service's own). */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(JdbcTemplate.class)
  static class JdbcUsageConfiguration {

    @Bean
    @ConditionalOnMissingBean(LlmUsagePort.class)
    @ConditionalOnBean(JdbcTemplate.class)
    LlmUsagePort llmUsage(JdbcTemplate jdbc) {
      return new JdbcLlmUsage(jdbc);
    }
  }

  @Bean
  @ConditionalOnMissingBean(LlmUsagePort.class)
  LlmUsagePort inMemoryLlmUsage() {
    LOG.warn(
        "llm usage kept in memory (no JdbcTemplate): daily limits and budgets are per replica"
            + " and reset on restart");
    return new InMemoryLlmUsage();
  }

  @Bean
  @ConditionalOnMissingBean
  LlmProviders llmProviders(Environment env, ObjectProvider<CustomLlmProvider> custom) {
    Map<String, Supplier<LlmProviderPort>> byId = new LinkedHashMap<>();
    custom.orderedStream().forEach(c -> byId.put(c.id(), c.factory()));
    return LlmProviderCatalog.providers(env, byId);
  }

  @Bean
  @ConditionalOnMissingBean
  LlmPricing llmPricing(Environment env) {
    return LlmProviderCatalog.pricing(env);
  }

  @Bean
  @ConditionalOnMissingBean
  LlmGateway llmGateway(
      LlmProviders providers,
      LlmUsagePort usage,
      LlmPricing pricing,
      ObjectProvider<Clock> clock,
      Environment env,
      ObjectProvider<OpenTelemetry> otel) {
    var metrics = new OtelLlmMetricsAdapter(PlatformMeter.of(otel), pricing.byId());
    return new LlmGateway(
        providers.ordered(),
        usage,
        pricing.byId(),
        pricing.defaults(),
        clock.getIfUnique(Clock::systemUTC),
        LlmProviderCatalog.rateLimitBackoff(env),
        metrics);
  }
}
