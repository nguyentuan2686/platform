package dev.platform.llm.adapter.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.llm.adapter.out.persistence.InMemoryLlmUsage;
import dev.platform.llm.adapter.out.persistence.JdbcLlmUsage;
import dev.platform.llm.adapter.out.provider.EchoLlmProvider;
import dev.platform.llm.application.LlmGateway;
import dev.platform.llm.application.LlmProviderPort;
import dev.platform.llm.application.LlmUsagePort;
import dev.platform.llm.domain.AllProvidersExhaustedException;
import dev.platform.llm.domain.LlmCompletion;
import dev.platform.llm.domain.LlmMessage;
import dev.platform.llm.domain.LlmRequest;
import dev.platform.llm.domain.LlmTier;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(OutputCaptureExtension.class)
class LlmAutoConfigurationTest {

  /** Enabled, no beans of the service: usage falls back to memory (no JdbcTemplate). */
  final ApplicationContextRunner enabled =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(LlmAutoConfiguration.class))
          .withPropertyValues("platform.llm.enabled=true");

  final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(LlmAutoConfiguration.class))
          .withPropertyValues("platform.llm.enabled=true")
          .withBean(LlmUsagePort.class, () -> Mockito.mock(LlmUsagePort.class));

  static List<String> ids(LlmProviders p) {
    return p.ordered().stream().map(LlmProviderPort::id).toList();
  }

  static LlmRequest ask(String question) {
    return new LlmRequest(
        List.of(new LlmMessage(LlmMessage.Role.USER, question)), 100, 0.2, LlmTier.FREE_ONLY);
  }

  /** A stand-in for an app's own offline provider (reading-tuvi's Q&amp;A fake). */
  record AppFake() implements LlmProviderPort {
    @Override
    public String id() {
      return "fake";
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
      return new LlmCompletion("app fake", id(), 1, 1);
    }
  }

  @Test
  void off_without_the_flag() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LlmAutoConfiguration.class))
        .run(
            ctx ->
                assertThat(ctx)
                    .hasNotFailed()
                    .doesNotHaveBean(LlmGateway.class)
                    .doesNotHaveBean(LlmUsagePort.class));
  }

  @Test
  void default_is_exactly_fake() {
    runner.run(
        ctx -> {
          assertThat(ctx).hasNotFailed();
          assertThat(ids(ctx.getBean(LlmProviders.class))).containsExactly("fake");
          assertThat(ctx.getBean(LlmProviders.class).ordered().get(0))
              .isInstanceOf(EchoLlmProvider.class);
        });
  }

  @Test
  void built_in_fake_echoes_through_the_gateway() {
    enabled.run(
        ctx -> {
          LlmCompletion out = ctx.getBean(LlmGateway.class).complete(ask("ping"));
          assertThat(out.text()).isEqualTo("ping");
          assertThat(out.provider()).isEqualTo("fake");
        });
  }

  @Test
  void built_in_fake_fail_mode_and_bad_mode() {
    enabled
        .withPropertyValues("LLM_FAKE_MODE=FAIL")
        .run(
            ctx ->
                assertThatThrownBy(() -> ctx.getBean(LlmGateway.class).complete(ask("ping")))
                    .isInstanceOf(AllProvidersExhaustedException.class));
    runner.withPropertyValues("LLM_FAKE_MODE=bogus").run(ctx -> assertThat(ctx).hasFailed());
  }

  @Test
  void custom_provider_replaces_the_built_in_one_of_its_id() {
    runner
        .withBean(
            "appFake", CustomLlmProvider.class, () -> new CustomLlmProvider("fake", AppFake::new))
        .withPropertyValues("LLM_PROVIDERS=fake")
        .run(
            ctx ->
                assertThat(ctx.getBean(LlmProviders.class).ordered())
                    .singleElement()
                    .isInstanceOf(AppFake.class));
  }

  @Test
  void custom_provider_is_built_only_when_listed() {
    runner
        .withBean(
            "other",
            CustomLlmProvider.class,
            () ->
                new CustomLlmProvider(
                    "other",
                    () -> {
                      throw new AssertionError("built although not listed");
                    }))
        .run(ctx -> assertThat(ids(ctx.getBean(LlmProviders.class))).containsExactly("fake"));
  }

  @Test
  void usage_is_jdbc_when_the_service_has_a_jdbc_template() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LlmAutoConfiguration.class))
        .withPropertyValues("platform.llm.enabled=true")
        .withBean(JdbcTemplate.class, () -> Mockito.mock(JdbcTemplate.class))
        .run(ctx -> assertThat(ctx.getBean(LlmUsagePort.class)).isInstanceOf(JdbcLlmUsage.class));
  }

  @Test
  void usage_is_in_memory_with_a_warning_without_a_database(CapturedOutput output) {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LlmAutoConfiguration.class))
        .withPropertyValues("platform.llm.enabled=true")
        .run(
            ctx -> {
              assertThat(ctx.getBean(LlmUsagePort.class)).isInstanceOf(InMemoryLlmUsage.class);
              assertThat(output.getAll()).contains("llm usage kept in memory");
            });
  }

  @Test
  void service_beans_win() {
    var own = Mockito.mock(LlmGateway.class);
    runner
        .withBean(LlmGateway.class, () -> own)
        .withBean(Clock.class, Clock::systemUTC)
        .run(ctx -> assertThat(ctx.getBean(LlmGateway.class)).isSameAs(own));
  }

  @Test
  void groq_without_key_is_skipped_with_warn(CapturedOutput output) {
    runner
        .withPropertyValues("LLM_PROVIDERS=groq,fake")
        .run(
            ctx -> {
              assertThat(ids(ctx.getBean(LlmProviders.class))).containsExactly("fake");
              assertThat(output.getAll()).contains("llm provider groq disabled: no api key");
            });
  }

  @Test
  void unknown_provider_fails_startup() {
    runner
        .withPropertyValues("LLM_PROVIDERS=bogus")
        .run(
            ctx ->
                assertThat(ctx)
                    .hasFailed()
                    .getFailure()
                    .rootCause()
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("unknown llm provider bogus"));
  }

  @Test
  void zero_providers_left_still_starts_with_an_error_log(CapturedOutput output) {
    runner
        .withPropertyValues("LLM_PROVIDERS=groq,gemini")
        .run(
            ctx -> {
              assertThat(ctx).hasNotFailed();
              assertThat(ids(ctx.getBean(LlmProviders.class))).isEmpty();
              assertThat(ctx).hasSingleBean(LlmGateway.class);
              assertThat(output.getAll()).contains("no llm provider enabled");
            });
  }

  @Test
  void keyed_providers_are_enabled_and_keyless_skipped() {
    runner
        .withPropertyValues("LLM_PROVIDERS=groq,gemini,fake", "GROQ_API_KEY=local-test-groq-key")
        .run(
            ctx -> {
              var providers = ctx.getBean(LlmProviders.class);
              assertThat(ids(providers)).containsExactly("groq", "fake");
              assertThat(providers.ordered().get(0).dailyRequestLimit()).isEqualTo(900);
            });
  }

  @Test
  void paid_provider_is_flagged_paid() {
    runner
        .withPropertyValues("LLM_PROVIDERS=paid,fake", "LLM_PAID_API_KEY=local-test-paid-key")
        .run(
            ctx -> {
              var providers = ctx.getBean(LlmProviders.class);
              assertThat(ids(providers)).containsExactly("paid", "fake");
              assertThat(providers.ordered().get(0).paid()).isTrue();
            });
  }

  @Test
  void claude_with_key_comes_first_and_serves_free_tier_by_default() {
    runner
        .withPropertyValues(
            "LLM_PROVIDERS=claude,groq,fake",
            "ANTHROPIC_API_KEY=local-test-anthropic-key",
            "GROQ_API_KEY=local-test-groq-key")
        .run(
            ctx -> {
              var providers = ctx.getBean(LlmProviders.class);
              assertThat(ids(providers)).containsExactly("claude", "groq", "fake");
              var claude = providers.ordered().get(0);
              assertThat(claude.paid()).isTrue();
              assertThat(claude.servesFreeTier()).isTrue();
              assertThat(claude.dailyRequestLimit()).isEqualTo(Integer.MAX_VALUE);
            });
  }

  @Test
  void claude_without_key_is_skipped_with_warn(CapturedOutput output) {
    runner
        .withPropertyValues("LLM_PROVIDERS=claude,fake")
        .run(
            ctx -> {
              assertThat(ids(ctx.getBean(LlmProviders.class))).containsExactly("fake");
              assertThat(output.getAll()).contains("llm provider claude disabled: no api key");
            });
  }

  @Test
  void claude_free_tier_can_be_turned_off() {
    runner
        .withPropertyValues(
            "LLM_PROVIDERS=claude",
            "ANTHROPIC_API_KEY=local-test-anthropic-key",
            "ANTHROPIC_SERVE_FREE_TIER=false")
        .run(
            ctx ->
                assertThat(ctx.getBean(LlmProviders.class).ordered().get(0).servesFreeTier())
                    .isFalse());
  }

  @Test
  void claude_pricing_defaults_and_overrides() {
    runner
        .withPropertyValues("ANTHROPIC_MONTHLY_BUDGET_USD=3")
        .run(
            ctx -> {
              var pricing = ctx.getBean(LlmPricing.class).byId();
              var claude = pricing.get("claude");
              assertThat(claude.inputUsdPerMTok()).isEqualByComparingTo("0.10");
              assertThat(claude.outputUsdPerMTok()).isEqualByComparingTo("0.50");
              assertThat(claude.cacheWriteUsdPerMTok()).isEqualByComparingTo("0.125");
              assertThat(claude.cacheReadUsdPerMTok()).isEqualByComparingTo("0.01");
              assertThat(claude.monthlyBudgetUsd()).isEqualByComparingTo("3");
            });
  }

  @Test
  void openrouter_and_cerebras_without_keys_are_skipped_with_warn(CapturedOutput output) {
    runner
        .withPropertyValues("LLM_PROVIDERS=openrouter,cerebras,fake")
        .run(
            ctx -> {
              assertThat(ids(ctx.getBean(LlmProviders.class))).containsExactly("fake");
              assertThat(output.getAll())
                  .contains("llm provider openrouter disabled: no api key")
                  .contains("llm provider cerebras disabled: no api key");
            });
  }

  @Test
  void openrouter_and_cerebras_with_keys_are_free_by_default() {
    runner
        .withPropertyValues(
            "LLM_PROVIDERS=claude,gemini,groq,openrouter,cerebras",
            "OPENROUTER_API_KEY=local-test-openrouter-key",
            "CEREBRAS_API_KEY=local-test-cerebras-key")
        .run(
            ctx -> {
              var providers = ctx.getBean(LlmProviders.class).ordered();
              assertThat(providers.stream().map(LlmProviderPort::id))
                  .containsExactly("openrouter", "cerebras");
              assertThat(providers)
                  .allSatisfy(
                      p -> {
                        assertThat(p.paid()).isFalse();
                        assertThat(p.servesFreeTier()).isTrue();
                      });
              assertThat(providers.get(0).dailyRequestLimit()).isEqualTo(45);
              assertThat(providers.get(1).dailyRequestLimit()).isEqualTo(900);
            });
  }

  @Test
  void openrouter_paid_model_is_env_only_priced_and_still_serves_free_tier() {
    runner
        .withPropertyValues(
            "LLM_PROVIDERS=openrouter",
            "OPENROUTER_API_KEY=local-test-openrouter-key",
            "OPENROUTER_MODEL=deepseek/deepseek-v4-flash",
            "OPENROUTER_PAID=true",
            "OPENROUTER_INPUT_USD_PER_MTOK=0.2",
            "OPENROUTER_OUTPUT_USD_PER_MTOK=0.8",
            "OPENROUTER_MONTHLY_BUDGET_USD=2")
        .run(
            ctx -> {
              var openrouter = ctx.getBean(LlmProviders.class).ordered().get(0);
              assertThat(openrouter.paid()).isTrue();
              assertThat(openrouter.servesFreeTier()).isTrue();
              assertThat(openrouter.dailyRequestLimit()).isEqualTo(Integer.MAX_VALUE);
              var pricing = ctx.getBean(LlmPricing.class).byId();
              assertThat(pricing.get("openrouter").inputUsdPerMTok()).isEqualByComparingTo("0.2");
              assertThat(pricing.get("openrouter").outputUsdPerMTok()).isEqualByComparingTo("0.8");
              assertThat(pricing.get("openrouter").monthlyBudgetUsd()).isEqualByComparingTo("2");
            });
  }

  @Test
  void openrouter_paid_can_stay_off_the_free_tier() {
    runner
        .withPropertyValues(
            "LLM_PROVIDERS=openrouter",
            "OPENROUTER_API_KEY=local-test-openrouter-key",
            "OPENROUTER_PAID=true",
            "OPENROUTER_SERVE_FREE_TIER=false")
        .run(
            ctx ->
                assertThat(ctx.getBean(LlmProviders.class).ordered().get(0).servesFreeTier())
                    .isFalse());
  }

  @Test
  void paid_provider_stays_off_the_free_tier() {
    runner
        .withPropertyValues("LLM_PROVIDERS=paid", "LLM_PAID_API_KEY=local-test-paid-key")
        .run(
            ctx ->
                assertThat(ctx.getBean(LlmProviders.class).ordered().get(0).servesFreeTier())
                    .isFalse());
  }

  @Test
  void bad_rate_limit_backoff_fails_startup() {
    runner.withPropertyValues("LLM_RATE_LIMIT_BACKOFF=1h").run(ctx -> assertThat(ctx).hasFailed());
  }

  @Test
  void rate_limit_backoff_is_configurable() {
    runner
        .withPropertyValues("LLM_RATE_LIMIT_BACKOFF=PT15M")
        .run(ctx -> assertThat(ctx).hasNotFailed().hasSingleBean(LlmGateway.class));
  }

  @Test
  void gateway_bean_is_built() {
    runner.run(ctx -> assertThat(ctx).hasSingleBean(LlmGateway.class));
  }

  @Test
  void whitespace_only_key_counts_as_missing() {
    runner
        .withPropertyValues("LLM_PROVIDERS=groq,fake", "GROQ_API_KEY= \n")
        .run(ctx -> assertThat(ids(ctx.getBean(LlmProviders.class))).containsExactly("fake"));
  }
}
