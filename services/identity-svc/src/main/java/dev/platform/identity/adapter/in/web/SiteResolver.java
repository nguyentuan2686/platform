package dev.platform.identity.adapter.in.web;

import dev.platform.identity.domain.Site;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Supplies a {@link Site} handler parameter from the {@code X-Site} header, never from the body or
 * the query: missing or empty is tử vi, {@code tuvi}, {@code astro} or {@code find} is that site,
 * anything else is a 400 on field {@code X-Site}.
 */
final class SiteResolver implements HandlerMethodArgumentResolver {

  static final String HEADER = "X-Site";

  @Override
  public boolean supportsParameter(MethodParameter parameter) {
    return parameter.getParameterType() == Site.class;
  }

  @Override
  public Site resolveArgument(
      MethodParameter parameter,
      ModelAndViewContainer mavContainer,
      NativeWebRequest webRequest,
      WebDataBinderFactory binderFactory) {
    return of(webRequest.getHeader(HEADER));
  }

  static Site of(String header) {
    if (header == null || header.isEmpty()) {
      return Site.TUVI;
    }
    return Site.parse(header).orElseThrow(InvalidSiteException::new);
  }

  /** An {@code X-Site} value outside the site keys; never echoed back. */
  static final class InvalidSiteException extends RuntimeException {

    InvalidSiteException() {
      super("must be tuvi, astro or find", null, false, false);
    }
  }
}
