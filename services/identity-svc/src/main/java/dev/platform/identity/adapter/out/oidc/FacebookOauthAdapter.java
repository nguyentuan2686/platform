package dev.platform.identity.adapter.out.oidc;

import com.nimbusds.jose.util.JSONObjectUtils;
import dev.platform.identity.application.IdTokenClaims;
import dev.platform.identity.application.OidcPort;
import dev.platform.identity.application.OidcUnavailableException;
import dev.platform.identity.application.UnauthenticatedException;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.LoginProvider;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.text.ParseException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Facebook Login (OAuth 2.0 authorization code, server-side exchange with the app secret). The
 * subject is the app-scoped user id from Graph {@code /me}; the email (only confirmed addresses are
 * returned, and only when granted) is optional and never matches an existing account. Tokens, codes
 * and profile data are never logged.
 */
public class FacebookOauthAdapter implements OidcPort {

  private static final Duration TIMEOUT = Duration.ofSeconds(10);
  private static final int MAX_NAME = 200;

  private final String appId;
  private final String appSecret;
  private final URI dialog;
  private final String graph;
  private final HttpClient http =
      HttpClient.newBuilder()
          .connectTimeout(Duration.ofSeconds(5))
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();

  public FacebookOauthAdapter(String appId, String appSecret, URI dialog, URI graph) {
    this.appId = appId;
    this.appSecret = appSecret;
    this.dialog = dialog;
    String g = graph.toString();
    this.graph = g.endsWith("/") ? g.substring(0, g.length() - 1) : g;
  }

  @Override
  public boolean enabled() {
    return true;
  }

  @Override
  public LoginProvider provider() {
    return LoginProvider.FACEBOOK;
  }

  @Override
  public boolean matchesAccountsByEmail() {
    return false;
  }

  /** The nonce and PKCE challenge are not sent: the code is redeemed with the app secret. */
  @Override
  public URI authorizationUri(String state, String nonce, String codeChallenge, URI redirectUri) {
    Map<String, String> query = new LinkedHashMap<>();
    query.put("client_id", appId);
    query.put("redirect_uri", redirectUri.toString());
    query.put("state", state);
    query.put("response_type", "code");
    query.put("scope", "public_profile,email");
    String base = dialog.toString();
    return URI.create(base + (base.contains("?") ? "&" : "?") + form(query));
  }

  @Override
  public IdTokenClaims exchange(String code, String codeVerifier, URI redirectUri) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("client_id", appId);
    params.put("redirect_uri", redirectUri.toString());
    params.put("client_secret", appSecret);
    params.put("code", code);
    Map<String, Object> token = getJson(URI.create(graph + "/oauth/access_token?" + form(params)));
    if (!(token.get("access_token") instanceof String accessToken) || accessToken.isBlank()) {
      throw new UnauthenticatedException();
    }
    Map<String, String> me = new LinkedHashMap<>();
    me.put("fields", "id,name,email");
    me.put("access_token", accessToken);
    me.put("appsecret_proof", proof(accessToken));
    Map<String, Object> profile = getJson(URI.create(graph + "/me?" + form(me)));
    if (!(profile.get("id") instanceof String id) || !id.matches("[0-9]{1,32}")) {
      throw new UnauthenticatedException();
    }
    Email email = null;
    if (profile.get("email") instanceof String address) {
      try {
        email = new Email(address);
      } catch (IllegalArgumentException e) {
        email = null; // catch-ok: untrusted input; an address we cannot use is simply not stored
      }
    }
    String name = profile.get("name") instanceof String n && n.length() <= MAX_NAME ? n : null;
    return new IdTokenClaims(id, email, email != null, null, name);
  }

  /** {@code appsecret_proof}: HMAC-SHA256 of the access token with the app secret, hex. */
  String proof(String accessToken) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(accessToken.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HmacSHA256 is always available", e);
    }
  }

  private Map<String, Object> getJson(URI uri) {
    HttpRequest request =
        HttpRequest.newBuilder(uri)
            .timeout(TIMEOUT)
            .header("Accept", "application/json")
            .GET()
            .build();
    HttpResponse<String> response;
    try {
      response = http.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw OidcUnavailableException.unreachable(LoginProvider.FACEBOOK, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw OidcUnavailableException.unreachable(LoginProvider.FACEBOOK, e);
    }
    int status = response.statusCode();
    if (status >= 400 && status < 500) {
      throw new UnauthenticatedException(); // a bad or replayed code, a revoked token
    }
    if (status != 200) {
      throw OidcUnavailableException.unreachable(LoginProvider.FACEBOOK, null);
    }
    try {
      return JSONObjectUtils.parse(response.body());
    } catch (ParseException e) {
      throw OidcUnavailableException.unreachable(LoginProvider.FACEBOOK, e);
    }
  }

  private static String form(Map<String, String> params) {
    return params.entrySet().stream()
        .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
        .collect(Collectors.joining("&"));
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
  }
}
