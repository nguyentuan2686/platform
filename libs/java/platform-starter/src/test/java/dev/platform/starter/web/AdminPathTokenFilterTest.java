package dev.platform.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

class AdminPathTokenFilterTest {

  static final String TOKEN = "local-test-admin-token";

  final List<Exception> resolved = new ArrayList<>();
  final HandlerExceptionResolver resolver =
      (request, response, handler, ex) -> {
        resolved.add(ex);
        return new ModelAndView();
      };

  private boolean passes(String token, String prefix, String uri, String presented)
      throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
    if (presented != null) {
      request.addHeader(AdminPathTokenFilter.HEADER, presented);
    }
    MockFilterChain chain = new MockFilterChain();
    new AdminPathTokenFilter(token, prefix, resolver, IllegalStateException::new)
        .doFilter(request, new MockHttpServletResponse(), chain);
    return chain.getRequest() != null;
  }

  @Test
  void encoded_cased_matrix_and_dot_segment_paths_are_guarded() throws Exception {
    for (String uri :
        List.of(
            "/admin/stats",
            "/admin",
            "/%61dmin/stats",
            "/ADMIN/stats",
            "/Admin/accounts",
            "/admin;x=y/stats",
            "/x/../admin/stats",
            "//admin/stats",
            "/x\\admin/stats")) {
      assertThat(passes(TOKEN, "/admin/", uri, null)).as(uri).isFalse();
      assertThat(passes(TOKEN, "/admin/", uri, "wrong")).as(uri).isFalse();
    }
    assertThat(resolved).allMatch(e -> e instanceof IllegalStateException);
  }

  @Test
  void the_right_token_passes() throws Exception {
    assertThat(passes(TOKEN, "/admin/", "/admin/stats", TOKEN)).isTrue();
    assertThat(passes(TOKEN, "/tuvi/admin/", "/tuvi/admin/dashboard", TOKEN)).isTrue();
  }

  @Test
  void an_unset_token_closes_the_api() throws Exception {
    assertThat(passes("", "/admin/", "/admin/stats", "")).isFalse();
  }

  @Test
  void paths_that_merely_contain_admin_are_not_guarded() throws Exception {
    assertThat(passes(TOKEN, "/admin/", "/shares/xxadminxx", null)).isTrue();
    assertThat(passes(TOKEN, "/admin/", "/administrator", null)).isTrue();
    assertThat(passes(TOKEN, "/tuvi/admin/", "/admin/stats", null)).isTrue();
    assertThat(passes(TOKEN, "/tuvi/admin/", "/tuvi/ADMIN/qa", null)).isFalse();
    assertThat(passes(TOKEN, "/tuvi/admin/", "/tuvi/%61dmin/qa", null)).isFalse();
  }

  @Test
  void the_prefix_must_be_a_segment() {
    assertThatThrownBy(() -> new AdminPathTokenFilter(TOKEN, "/admin", resolver, null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
