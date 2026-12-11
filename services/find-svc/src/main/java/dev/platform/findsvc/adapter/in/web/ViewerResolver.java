package dev.platform.findsvc.adapter.in.web;

import dev.platform.findsvc.application.port.IdentityPort;
import dev.platform.findsvc.domain.Viewer;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Resolves a {@link Viewer} controller argument from the bearer token. */
public class ViewerResolver implements HandlerMethodArgumentResolver {

  private static final String BEARER = "Bearer ";

  private final IdentityPort identity;

  public ViewerResolver(IdentityPort identity) {
    this.identity = identity;
  }

  @Override
  public boolean supportsParameter(MethodParameter parameter) {
    return Viewer.class.equals(parameter.getParameterType());
  }

  @Override
  public Object resolveArgument(
      MethodParameter parameter,
      ModelAndViewContainer mavContainer,
      NativeWebRequest request,
      WebDataBinderFactory binderFactory) {
    String header = request.getHeader(HttpHeaders.AUTHORIZATION);
    if (header == null
        || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())
        || header.length() == BEARER.length()) {
      throw unauthenticated();
    }
    String token = header.substring(BEARER.length()).trim();
    if (token.isEmpty()) {
      throw unauthenticated();
    }
    return identity.resolve(token).orElseThrow(ViewerResolver::unauthenticated);
  }

  private static FindProblem unauthenticated() {
    return new FindProblem(HttpStatus.UNAUTHORIZED, "unauthenticated");
  }
}
