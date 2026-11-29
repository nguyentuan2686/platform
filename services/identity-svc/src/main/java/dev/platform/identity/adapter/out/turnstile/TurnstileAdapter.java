package dev.platform.identity.adapter.out.turnstile;

import com.nimbusds.jose.util.JSONObjectUtils;
import dev.platform.identity.application.AuthUnavailableException;
import dev.platform.identity.application.HumanCheckFailedException;
import dev.platform.identity.application.HumanCheckPort;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Duration;
import java.util.Optional;

/**
 * Cloudflare Turnstile siteverify. The token and the client address go only to Cloudflare; neither
 * is logged. Without a secret every check passes (one WARN at startup, from the configuration).
 */
public final class TurnstileAdapter implements HumanCheckPort {

  static final URI SITEVERIFY =
      URI.create("https://challenges.cloudflare.com/turnstile/v0/siteverify");
  private static final int MAX_TOKEN = 2048;
  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  private final String secret;
  private final URI endpoint;
  private final HttpClient http =
      HttpClient.newBuilder()
          .connectTimeout(TIMEOUT)
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();

  public TurnstileAdapter(String secret, URI endpoint) {
    this.secret = secret == null ? "" : secret.strip();
    this.endpoint = endpoint;
  }

  @Override
  public boolean enabled() {
    return !secret.isEmpty();
  }

  @Override
  public void verify(String token, Optional<String> clientIp) {
    if (!enabled()) {
      return;
    }
    if (token == null || token.isBlank() || token.length() > MAX_TOKEN) {
      throw new HumanCheckFailedException();
    }
    StringBuilder form =
        new StringBuilder("secret=")
            .append(encode(secret))
            .append("&response=")
            .append(encode(token));
    clientIp
        .filter(ip -> ip.length() <= 64)
        .ifPresent(ip -> form.append("&remoteip=").append(encode(ip)));
    HttpRequest request =
        HttpRequest.newBuilder(endpoint)
            .timeout(TIMEOUT)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form.toString()))
            .build();
    HttpResponse<String> response;
    try {
      response = http.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw new AuthUnavailableException("turnstile unreachable", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AuthUnavailableException("turnstile interrupted", e);
    }
    if (response.statusCode() != 200) {
      throw new AuthUnavailableException("turnstile answered " + response.statusCode(), null);
    }
    try {
      if (!Boolean.TRUE.equals(JSONObjectUtils.parse(response.body()).get("success"))) {
        throw new HumanCheckFailedException();
      }
    } catch (ParseException e) {
      throw new AuthUnavailableException("turnstile answer unreadable", e);
    }
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
