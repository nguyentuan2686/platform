package dev.platform.identity.adapter.config;

import dev.platform.identity.adapter.in.schedule.PageViewRetentionJob;
import dev.platform.identity.adapter.in.web.AdminTokenFilter;
import dev.platform.identity.adapter.out.persistence.JdbcAdminStatsRepository;
import dev.platform.identity.adapter.out.persistence.JdbcPageViewRepository;
import dev.platform.identity.application.AdminStatsUseCase;
import dev.platform.identity.application.PageViewUseCase;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** The owner's read-only stats API ({@code /admin/**}), its guard and the page-view store. */
@Configuration(proxyBeanMethods = false)
class AdminStatsConfiguration {

  @Bean
  AdminStatsUseCase adminStatsUseCase(JdbcClient jdbc, Clock clock) {
    return new AdminStatsUseCase(new JdbcAdminStatsRepository(jdbc), clock);
  }

  @Bean
  PageViewUseCase pageViewUseCase(JdbcTemplate jdbc, Clock clock, TransactionOperations tx) {
    return new PageViewUseCase(new JdbcPageViewRepository(jdbc), clock, tx);
  }

  @Bean
  PageViewRetentionJob pageViewRetentionJob(
      PageViewUseCase pageViews,
      @Value("${identity.page-views.retention-interval:PT24H}") Duration interval) {
    return new PageViewRetentionJob(pageViews, interval);
  }

  /** Closed (always 401) while ADMIN_API_TOKEN is empty. */
  @Bean
  AdminTokenFilter adminTokenFilter(
      @Value("${identity.admin.api-token:}") String token,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
    return new AdminTokenFilter(token, resolver);
  }
}
