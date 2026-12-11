package dev.platform.findsvc.adapter.in.web;

import dev.platform.findsvc.application.port.IdentityPort;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
public class FindWebConfiguration implements WebMvcConfigurer {

  private final IdentityPort identity;

  FindWebConfiguration(IdentityPort identity) {
    this.identity = identity;
  }

  @Override
  public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
    resolvers.add(new ViewerResolver(identity));
  }
}
