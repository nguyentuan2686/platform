package dev.platform.reading.tuvi.adapter.config;

import dev.platform.llm.adapter.config.CustomLlmProvider;
import dev.platform.reading.tuvi.adapter.out.llm.FakeLlmProvider;
import dev.platform.reading.tuvi.adapter.out.llm.FakeMode;
import java.time.Clock;
import java.util.Locale;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The LLM gateway comes from llm-core's auto-configuration ({@code platform.llm.enabled: true} in
 * application.yml; env vars in docs/runbooks/llm-gateway.md). This site adds its own offline {@code
 * fake} provider ({@code LLM_FAKE_MODE} ok, fail or unsafe), which reads the Q&amp;A prompts.
 */
@Configuration(proxyBeanMethods = false)
class LlmConfiguration {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  CustomLlmProvider tuviFakeLlmProvider(Environment env) {
    return new CustomLlmProvider(
        "fake",
        () -> {
          String mode = env.getProperty("LLM_FAKE_MODE", "ok").strip().toUpperCase(Locale.ROOT);
          return new FakeLlmProvider(FakeMode.valueOf(mode));
        });
  }
}
