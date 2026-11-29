package dev.platform.identity.adapter.out.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.application.IdTokenClaims;
import dev.platform.identity.application.OidcUnavailableException;
import dev.platform.identity.application.UnauthenticatedException;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.support.FakeHttp;
import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class FacebookOauthAdapterTest {

  static final URI REDIRECT = URI.create("https://xem.example/vi/dang-nhap/facebook");

  FakeHttp graph = new FakeHttp();
  FacebookOauthAdapter adapter =
      new FacebookOauthAdapter(
          "app-1",
          "app-secret",
          URI.create("https://www.facebook.com/v21.0/dialog/oauth"),
          graph.uri("/v21.0"));

  @AfterEach
  void stop() {
    graph.close();
  }

  @Test
  void the_dialog_url_carries_app_redirect_state_and_scopes_but_no_pkce() {
    URI url = adapter.authorizationUri("st", "nonce", "challenge", REDIRECT);

    assertThat(url.toString())
        .startsWith("https://www.facebook.com/v21.0/dialog/oauth?client_id=app-1")
        .contains("redirect_uri=https%3A%2F%2Fxem.example%2Fvi%2Fdang-nhap%2Ffacebook")
        .contains("state=st")
        .contains("scope=public_profile%2Cemail")
        .doesNotContain("challenge")
        .doesNotContain("nonce");
    assertThat(adapter.provider()).isEqualTo(LoginProvider.FACEBOOK);
    assertThat(adapter.matchesAccountsByEmail()).isFalse();
    assertThat(adapter.enabled()).isTrue();
  }

  @Test
  void exchange_reads_id_name_and_email_with_an_appsecret_proof() {
    graph.answer("/v21.0/oauth/access_token", 200, "{\"access_token\":\"AT\"}");
    graph.answer(
        "/v21.0/me", 200, "{\"id\":\"1234567\",\"name\":\"Tuấn\",\"email\":\"T@Example.com\"}");

    IdTokenClaims claims = adapter.exchange("code-1", "ignored", REDIRECT);

    assertThat(claims.subject()).isEqualTo("1234567");
    assertThat(claims.email().value()).isEqualTo("t@example.com");
    assertThat(claims.emailVerified()).isTrue();
    assertThat(claims.displayName()).isEqualTo("Tuấn");
    assertThat(claims.nonce()).isNull();
    assertThat(graph.requests.get(0).query())
        .contains("client_secret=app-secret")
        .contains("code=code-1");
    assertThat(graph.requests.get(1).query())
        .contains("fields=id%2Cname%2Cemail")
        .contains("appsecret_proof=" + adapter.proof("AT"));
    assertThat(adapter.proof("AT")).hasSize(64);
  }

  @Test
  void a_profile_without_email_or_with_an_unusable_one_has_no_email() {
    graph.answer("/v21.0/oauth/access_token", 200, "{\"access_token\":\"AT\"}");
    graph.answer("/v21.0/me", 200, "{\"id\":\"42\",\"email\":\"not an email\"}");

    IdTokenClaims claims = adapter.exchange("c", "v", REDIRECT);

    assertThat(claims.email()).isNull();
    assertThat(claims.emailVerified()).isFalse();
    assertThat(claims.displayName()).isNull();
  }

  @Test
  void refused_codes_bad_ids_and_outages_map_to_401_or_503() {
    graph.answer("/v21.0/oauth/access_token", 400, "{\"error\":{}}");
    assertThatThrownBy(() -> adapter.exchange("c", "v", REDIRECT))
        .isInstanceOf(UnauthenticatedException.class);

    graph.answer("/v21.0/oauth/access_token", 200, "{}");
    assertThatThrownBy(() -> adapter.exchange("c", "v", REDIRECT))
        .isInstanceOf(UnauthenticatedException.class);

    graph.answer("/v21.0/oauth/access_token", 200, "{\"access_token\":\"AT\"}");
    graph.answer("/v21.0/me", 200, "{\"id\":\"not-numeric\"}");
    assertThatThrownBy(() -> adapter.exchange("c", "v", REDIRECT))
        .isInstanceOf(UnauthenticatedException.class);

    graph.answer("/v21.0/me", 502, "{}");
    assertThatThrownBy(() -> adapter.exchange("c", "v", REDIRECT))
        .isInstanceOf(OidcUnavailableException.class)
        .hasMessage("Facebook login is unavailable");

    graph.answer("/v21.0/me", 200, "garbage");
    assertThatThrownBy(() -> adapter.exchange("c", "v", REDIRECT))
        .isInstanceOf(OidcUnavailableException.class);
  }

  @Test
  void the_disabled_stand_in_names_its_provider() {
    DisabledOidcAdapter off = new DisabledOidcAdapter(LoginProvider.FACEBOOK);

    assertThat(off.enabled()).isFalse();
    assertThat(off.matchesAccountsByEmail()).isFalse();
    assertThatThrownBy(() -> off.exchange("c", "v", REDIRECT))
        .hasMessage("Facebook login is not configured");
    assertThatThrownBy(() -> off.authorizationUri("s", "n", "c", REDIRECT))
        .isInstanceOf(OidcUnavailableException.class);
  }
}
