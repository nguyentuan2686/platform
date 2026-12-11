package dev.platform.starter.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.Supplier;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Guards an operator API: a request under {@code prefix} (for example {@code /admin/}) needs {@code
 * X-Admin-Token} equal to the configured token (constant-time compare); with no token configured
 * the API is closed. The decision is made on the path without the context path, lower case, matched
 * as a segment prefix. Anything that could be decoded or normalised into a different path ({@code
 * %}, {@code ;}, {@code \}, {@code ..}, {@code //}) is always guarded, so {@code /%61dmin/x},
 * {@code /admin;x=y/x} or {@code /x/../admin/x} cannot slip past. The 401 is raised through the
 * exception resolver with the service's own exception, so it has the platform problem shape and
 * trace_id; the token is never logged.
 */
public class AdminPathTokenFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Admin-Token";

  private final byte[] token;
  private final String prefix;
  private final HandlerExceptionResolver resolver;
  private final Supplier<? extends RuntimeException> unauthenticated;

  /**
   * @param prefix the guarded path prefix, lower case, starting and ending with {@code /}
   */
  public AdminPathTokenFilter(
      String token,
      String prefix,
      HandlerExceptionResolver resolver,
      Supplier<? extends RuntimeException> unauthenticated) {
    if (!prefix.startsWith("/") || !prefix.endsWith("/")) {
      throw new IllegalArgumentException("prefix must start and end with /");
    }
    this.token = token.getBytes(StandardCharsets.UTF_8);
    this.prefix = prefix.toLowerCase(Locale.ROOT);
    this.resolver = resolver;
    this.unauthenticated = unauthenticated;
  }

  /** True when the request must present the admin token. */
  public boolean guards(HttpServletRequest request) {
    String path = request.getRequestURI().substring(request.getContextPath().length());
    if (path.contains("%")
        || path.contains(";")
        || path.contains("\\")
        || path.contains("..")
        || path.contains("//")) {
      return true;
    }
    String lower = path.toLowerCase(Locale.ROOT);
    return lower.startsWith(prefix) || lower.equals(prefix.substring(0, prefix.length() - 1));
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !guards(request);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String presented = request.getHeader(HEADER);
    if (token.length > 0
        && presented != null
        && MessageDigest.isEqual(presented.getBytes(StandardCharsets.UTF_8), token)) {
      chain.doFilter(request, response);
      return;
    }
    resolver.resolveException(request, response, null, unauthenticated.get());
  }
}
