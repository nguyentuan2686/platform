package dev.platform.identity.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.identity.application.UnauthenticatedException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

class AdminTokenFilterTest {

  final List<Exception> resolved = new ArrayList<>();
  final HandlerExceptionResolver resolver =
      (request, response, handler, ex) -> {
        resolved.add(ex);
        return new ModelAndView();
      };

  private boolean passes(String token, String path, String presented) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
    if (presented != null) {
      request.addHeader(AdminTokenFilter.HEADER, presented);
    }
    MockFilterChain chain = new MockFilterChain();
    new AdminTokenFilter(token, resolver).doFilter(request, new MockHttpServletResponse(), chain);
    return chain.getRequest() != null;
  }

  @Test
  void the_right_token_passes() throws Exception {
    assertThat(passes("local-test-admin-token", "/admin/stats", "local-test-admin-token")).isTrue();
    assertThat(resolved).isEmpty();
  }

  @Test
  void a_missing_or_wrong_token_is_401() throws Exception {
    assertThat(passes("local-test-admin-token", "/admin/stats", null)).isFalse();
    assertThat(passes("local-test-admin-token", "/admin/accounts", "nope")).isFalse();
    assertThat(passes("local-test-admin-token", "/%61dmin/stats", "nope")).isFalse();
    assertThat(resolved).hasSize(3).allMatch(e -> e instanceof UnauthenticatedException);
  }

  @Test
  void an_unset_token_closes_the_admin_api() throws Exception {
    assertThat(passes("", "/admin/stats", "")).isFalse();
    assertThat(passes("", "/admin/traffic", "anything")).isFalse();
  }

  @Test
  void other_paths_are_not_guarded() throws Exception {
    assertThat(passes("local-test-admin-token", "/internal/page-views", null)).isTrue();
    assertThat(passes("", "/me", null)).isTrue();
    assertThat(passes("local-test-admin-token", "/shares/xxadminxx", null)).isTrue();
  }
}
