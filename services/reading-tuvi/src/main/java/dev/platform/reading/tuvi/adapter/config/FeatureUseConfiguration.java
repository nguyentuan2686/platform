package dev.platform.reading.tuvi.adapter.config;

import dev.platform.reading.core.adapter.out.persistence.JdbcQaDashboardRepository;
import dev.platform.reading.core.application.qa.admin.QaDashboardUseCase;
import dev.platform.reading.tuvi.adapter.out.persistence.JdbcFeatureUse;
import dev.platform.reading.tuvi.application.usage.FeatureUseUseCase;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** Free-tool counters and the owner's dashboard ({@code /tuvi/admin/dashboard}). */
@Configuration(proxyBeanMethods = false)
class FeatureUseConfiguration {

  @Bean
  FeatureUseUseCase featureUseUseCase(JdbcTemplate jdbc, Clock clock) {
    return new FeatureUseUseCase(new JdbcFeatureUse(jdbc), clock);
  }

  @Bean
  QaDashboardUseCase qaDashboardUseCase(JdbcTemplate jdbc, Clock clock) {
    return new QaDashboardUseCase(new JdbcQaDashboardRepository(jdbc), clock);
  }
}
