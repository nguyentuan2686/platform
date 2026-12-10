package dev.platform.reading.tuvi.adapter.config;

import dev.platform.reading.core.adapter.out.persistence.JdbcQaAdminRepository;
import dev.platform.reading.core.application.qa.QaTextCipherPort;
import dev.platform.reading.core.application.qa.admin.QaAdminUseCase;
import dev.platform.reading.tuvi.adapter.in.web.AdminTokenFilter;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** The owner's Q&A review API ({@code /tuvi/admin/qa}) and its admin-token guard. */
@Configuration(proxyBeanMethods = false)
class QaAdminConfiguration {

  @Bean
  QaAdminUseCase qaAdminUseCase(JdbcTemplate jdbc, QaTextCipherPort cipher, Clock clock) {
    return new QaAdminUseCase(new JdbcQaAdminRepository(jdbc), cipher, clock);
  }

  /** Closed (always 401) while ADMIN_API_TOKEN is empty. */
  @Bean
  AdminTokenFilter adminTokenFilter(
      @Value("${qa.admin-token:}") String token,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
    return new AdminTokenFilter(token, resolver);
  }
}
