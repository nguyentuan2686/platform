package dev.platform.reading.tuvi.adapter.in.web;

import dev.platform.reading.core.application.qa.UnauthenticatedException;
import dev.platform.starter.web.AdminPathTokenFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Guards the owner's API under {@code /tuvi/admin/} with {@code X-Admin-Token} = {@code
 * ADMIN_API_TOKEN} (the platform {@link AdminPathTokenFilter}: decoded-path segment prefix, encoded
 * or non-normalised paths always guarded, closed while the token is unset).
 */
public class AdminTokenFilter extends AdminPathTokenFilter {

  public static final String HEADER = AdminPathTokenFilter.HEADER;

  public AdminTokenFilter(String token, HandlerExceptionResolver resolver) {
    super(token, "/tuvi/admin/", resolver, UnauthenticatedException::new);
  }
}
