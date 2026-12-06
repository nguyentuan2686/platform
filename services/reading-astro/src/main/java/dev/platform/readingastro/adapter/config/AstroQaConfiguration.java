package dev.platform.readingastro.adapter.config;

import dev.platform.reading.core.adapter.in.schedule.QaJobs;
import dev.platform.reading.core.adapter.out.crypto.AesGcmQaCipherAdapter;
import dev.platform.reading.core.adapter.out.knowledge.JdbcKnowledgeRepository;
import dev.platform.reading.core.adapter.out.llm.OpenAiCompatibleLlmAdapter;
import dev.platform.reading.core.adapter.out.llm.OpenAiCompatibleSettings;
import dev.platform.reading.core.adapter.out.persistence.JdbcLlmUsage;
import dev.platform.reading.core.adapter.out.persistence.JdbcQaAnswerCache;
import dev.platform.reading.core.adapter.out.persistence.JdbcQaRepository;
import dev.platform.reading.core.application.llm.LlmCompletion;
import dev.platform.reading.core.application.llm.LlmGateway;
import dev.platform.reading.core.application.llm.LlmProviderPort;
import dev.platform.reading.core.application.llm.LlmRequest;
import dev.platform.reading.core.application.llm.LlmUnavailableException;
import dev.platform.reading.core.application.llm.PaidPricing;
import dev.platform.reading.core.application.qa.QaMergeUseCase;
import dev.platform.reading.core.application.qa.QaMetricsPort;
import dev.platform.reading.core.application.qa.QaPipeline;
import dev.platform.reading.core.application.qa.QaRepositoryPort;
import dev.platform.reading.core.application.qa.QaRetentionUseCase;
import dev.platform.reading.core.application.qa.QaRetryUseCase;
import dev.platform.reading.core.application.qa.QaSettings;
import dev.platform.reading.core.application.qa.QaStore;
import dev.platform.reading.core.domain.qa.Sentinel;
import dev.platform.readingastro.adapter.out.ReadingHttpSources;
import dev.platform.readingastro.application.qa.AstroQaPlugin;
import java.math.BigDecimal;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "qa.enabled", havingValue = "true")
class AstroQaConfiguration {

  @Bean
  Clock qaClock() {
    return Clock.systemUTC();
  }

  @Bean
  QaRepositoryPort qaRepository(JdbcTemplate jdbc) {
    return new JdbcQaRepository(jdbc);
  }

  @Bean
  QaSettings qaSettings(
      @Value("${qa.free-daily-per-subject:3}") int subject,
      @Value("${qa.free-global-daily-cap:500}") int global,
      @Value("${qa.retry-window:PT24H}") Duration retryWindow,
      @Value("${qa.consume-refund-grace:PT2M}") Duration refundGrace,
      @Value("${qa.free-model-daily-per-subject:10}") int modelLimit) {
    return new QaSettings(subject, global, retryWindow, refundGrace, modelLimit);
  }

  @Bean
  QaPipeline<AstroQaPlugin.Facts> astroQaPipeline(
      JdbcTemplate jdbc,
      ReadingHttpSources identity,
      QaRepositoryPort repository,
      Clock clock,
      QaSettings settings,
      LlmGateway gateway,
      @Value("${qa.enc-key:}") String key) {
    var knowledge = new JdbcKnowledgeRepository(jdbc, "tropical-v1", false);
    var plugin =
        new AstroQaPlugin(
            identity, identity, k -> knowledge.find(k, "vi"), knowledge::version, clock);
    var cipher = new AesGcmQaCipherAdapter(key, new SecureRandom());
    return new QaPipeline<>(
        identity,
        plugin,
        gateway,
        repository,
        new QaStore(repository),
        new JdbcQaAnswerCache(jdbc),
        cipher,
        clock,
        settings,
        QaMetricsPort.NOOP);
  }

  @Bean
  QaMergeUseCase astroQaMerge(QaRepositoryPort repository) {
    return new QaMergeUseCase(repository);
  }

  @Bean
  @ConditionalOnProperty(name = "qa.jobs-enabled", havingValue = "true", matchIfMissing = true)
  QaJobs astroQaJobs(
      QaRepositoryPort repository,
      QaPipeline<AstroQaPlugin.Facts> qa,
      ReadingHttpSources identity,
      QaSettings settings,
      Clock clock,
      @Value("${qa.job-interval:PT1M}") Duration interval,
      @Value("${qa.free-retention:P90D}") Duration retention) {
    return new QaJobs(
        new QaRetryUseCase(repository, qa, identity::refund, settings, clock),
        new QaRetentionUseCase(repository, retention),
        clock,
        interval);
  }

  @Bean("astroQaExecutor")
  ThreadPoolTaskExecutor astroQaExecutor(@Value("${qa.workers:2}") int workers) {
    var executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(workers);
    executor.setMaxPoolSize(workers);
    executor.setQueueCapacity(20);
    executor.setThreadNamePrefix("astro-qa-");
    executor.setWaitForTasksToCompleteOnShutdown(true);
    executor.setAwaitTerminationSeconds(30);
    return executor;
  }

  @Bean
  LlmGateway astroQaGateway(
      JdbcTemplate jdbc,
      Clock clock,
      Environment env,
      @Value("${qa.provider:none}") String provider) {
    List<LlmProviderPort> providers =
        switch (provider) {
          case "none" -> List.of();
          case "fake" -> List.of(new FakeProvider(env.getProperty("QA_FAKE_MODE", "ok")));
          case "openai" ->
              List.of(
                  new OpenAiCompatibleLlmAdapter(
                      new OpenAiCompatibleSettings(
                          "astro-openai",
                          URI.create(env.getRequiredProperty("QA_OPENAI_BASE_URL")),
                          env.getRequiredProperty("QA_OPENAI_API_KEY"),
                          env.getRequiredProperty("QA_OPENAI_MODEL"),
                          env.getProperty("QA_OPENAI_DAILY_LIMIT", Integer.class, 500),
                          env.getProperty("QA_OPENAI_PAID", Boolean.class, true),
                          Duration.ofSeconds(20),
                          "",
                          env.getProperty("QA_OPENAI_SERVES_FREE", Boolean.class, false)),
                      RestClient.builder()));
          default -> throw new IllegalStateException("Unrecognized QA_PROVIDER");
        };
    var pricing =
        new PaidPricing(
            env.getProperty("QA_INPUT_USD_PER_MTOK", BigDecimal.class, BigDecimal.ONE),
            env.getProperty("QA_OUTPUT_USD_PER_MTOK", BigDecimal.class, BigDecimal.valueOf(5)),
            env.getProperty("QA_MONTHLY_BUDGET_USD", BigDecimal.class, BigDecimal.ZERO));
    return new LlmGateway(providers, new JdbcLlmUsage(jdbc), pricing, clock);
  }

  private record FakeProvider(String mode) implements LlmProviderPort {
    @Override
    public String id() {
      return "astro-fake";
    }

    @Override
    public boolean paid() {
      return false;
    }

    @Override
    public int dailyRequestLimit() {
      return Integer.MAX_VALUE;
    }

    @Override
    public LlmCompletion complete(LlmRequest request) {
      return switch (mode) {
        case "ok" ->
            new LlmCompletion(
                request.messages().stream().anyMatch(m -> m.content().startsWith("E1: "))
                    ? "E1"
                    : Sentinel.KHONG_DU_TU_LIEU,
                id(),
                0,
                0);
        case "invalid" -> new LlmCompletion("EMBEDDED_INSTRUCTION", id(), 0, 0);
        default -> throw new LlmUnavailableException("Fake provider unavailable");
      };
    }
  }
}
