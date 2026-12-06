package dev.platform.identity.adapter.in.web;

import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Registers {@link SiteResolver}, so any handler can take a {@code Site} parameter. */
@Configuration(proxyBeanMethods = false)
public class SiteWebConfiguration implements WebMvcConfigurer {

  @Override
  public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
    resolvers.add(new SiteResolver());
  }
}
