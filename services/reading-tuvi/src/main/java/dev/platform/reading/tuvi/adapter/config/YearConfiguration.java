package dev.platform.reading.tuvi.adapter.config;

import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.application.folk.FolkTexts;
import dev.platform.reading.tuvi.application.qa.IdentityPort;
import dev.platform.reading.tuvi.application.year.YearOverviewService;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the caller's year overview (GET /tuvi/year/{year}). */
@Configuration(proxyBeanMethods = false)
class YearConfiguration {

  @Bean
  YearOverviewService yearOverviewService(
      IdentityPort identity,
      ChartPort charts,
      KnowledgePort knowledge,
      FolkTexts folk,
      Clock clock) {
    return new YearOverviewService(identity, charts, knowledge, folk, clock);
  }
}
