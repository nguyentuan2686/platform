package dev.platform.findsvc.adapter.in.web;

import dev.platform.findsvc.application.port.AccountRequired;
import dev.platform.findsvc.application.port.IdentityPort;
import dev.platform.findsvc.application.port.IdentityUnavailable;
import dev.platform.findsvc.domain.Viewer;
import java.lang.reflect.ParameterizedType;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Resolves a {@link Viewer} controller argument from the bearer token. A {@code Optional<Viewer>}
 * argument is for public reads: no token, a token identity-svc does not accept, a guest session or
 * identity-svc being down all read as anonymous.
 */
public class ViewerResolver implements HandlerMethodArgumentResolver {

  private static final Logger log = LoggerFactory.getLogger(ViewerResolver.class);
  private static final String BEARER = "Bearer ";

  private final IdentityPort identity;

  public ViewerResolver(IdentityPort identity) {
    this.identity = identity;
  }

  @Override
  public boolean supportsParameter(MethodParameter parameter) {
    return Viewer.class.equals(parameter.getParameterType()) || isOptionalViewer(parameter);
  }

  private static boolean isOptionalViewer(MethodParameter parameter) {
    return Optional.class.equals(parameter.getParameterType())
        && parameter.getGenericParameterType() instanceof ParameterizedType type
        && Viewer.class.equals(type.getActualTypeArguments()[0]);
  }

  @Override
  public Object resolveArgument(
      MethodParameter parameter,
      ModelAndViewContainer mavContainer,
      NativeWebRequest request,
      WebDataBinderFactory binderFactory) {
    var token = token(request.getHeader(HttpHeaders.AUTHORIZATION));
    if (isOptionalViewer(parameter)) {
      if (token.isEmpty()) {
        return Optional.empty();
      }
      try {
        return identity.resolve(token.get());
      } catch (IdentityUnavailable down) {
        // A public read degrades to the anonymous view; the token itself is never logged.
        log.warn(
            "identity-svc unavailable, serving the anonymous view: {}", down.getMessage(), down);
        return Optional.empty();
      } catch (AccountRequired guest) {
        // catch-ok: a guest session may read public posts; it is simply not an owner.
        return Optional.empty();
      }
    }
    return identity
        .resolve(token.orElseThrow(ViewerResolver::unauthenticated))
        .orElseThrow(ViewerResolver::unauthenticated);
  }

  private static Optional<String> token(String header) {
    if (header == null
        || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())
        || header.length() == BEARER.length()) {
      return Optional.empty();
    }
    var token = header.substring(BEARER.length()).trim();
    return token.isEmpty() ? Optional.empty() : Optional.of(token);
  }

  private static FindProblem unauthenticated() {
    return new FindProblem(HttpStatus.UNAUTHORIZED, "unauthenticated");
  }
}
