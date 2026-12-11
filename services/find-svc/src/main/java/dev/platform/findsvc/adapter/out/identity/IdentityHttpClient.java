package dev.platform.findsvc.adapter.out.identity;

import dev.platform.findsvc.application.port.AccountRequired;
import dev.platform.findsvc.application.port.IdentityPort;
import dev.platform.findsvc.application.port.IdentityUnavailable;
import dev.platform.findsvc.domain.Viewer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Resolves a bearer token through identity-svc {@code GET /me} for the find site. */
public class IdentityHttpClient implements IdentityPort {

  private static final Logger log = LoggerFactory.getLogger(IdentityHttpClient.class);

  static final Duration TTL = Duration.ofSeconds(30);
  private static final Duration TIMEOUT = Duration.ofSeconds(3);
  private static final int MAX_CACHED = 10_000;

  private record Cached(Viewer viewer, Instant expiresAt) {}

  private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
  private final ConcurrentHashMap<String, Cached> cache = new ConcurrentHashMap<>();
  private final JsonMapper json;
  private final URI identity;
  private final String internalToken;
  private final Clock clock;

  public IdentityHttpClient(
      JsonMapper json, String identityUrl, String internalToken, Clock clock) {
    this.json = json;
    this.identity = URI.create(identityUrl.endsWith("/") ? identityUrl : identityUrl + "/");
    this.internalToken = internalToken;
    this.clock = clock;
  }

  @Override
  public Optional<Viewer> resolve(String bearerToken) {
    String key = hash(bearerToken);
    Instant now = clock.instant();
    Cached hit = cache.get(key);
    if (hit != null && now.isBefore(hit.expiresAt())) {
      return Optional.of(hit.viewer());
    }
    var viewer = fetch(bearerToken);
    viewer.ifPresent(v -> remember(key, v, now));
    return viewer;
  }

  private void remember(String key, Viewer viewer, Instant now) {
    if (cache.size() >= MAX_CACHED) {
      cache.values().removeIf(c -> !now.isBefore(c.expiresAt()));
    }
    if (cache.size() < MAX_CACHED) {
      cache.put(key, new Cached(viewer, now.plus(TTL)));
    }
  }

  private Optional<Viewer> fetch(String bearerToken) {
    var request =
        HttpRequest.newBuilder(identity.resolve("me"))
            .timeout(TIMEOUT)
            .header("X-Internal-Token", internalToken)
            .header("X-Site", "find")
            .header("Authorization", "Bearer " + bearerToken)
            .GET()
            .build();
    HttpResponse<String> response;
    try {
      response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    } catch (IOException failure) {
      throw new IdentityUnavailable("identity-svc request failed", failure);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IdentityUnavailable("identity-svc request interrupted", interrupted);
    }
    int status = response.statusCode();
    if (status == 401) {
      return Optional.empty();
    }
    if (status != 200) {
      log.warn("identity-svc answered {} for GET /me", status);
      throw new IdentityUnavailable("identity-svc answered " + status, null);
    }
    return parse(response.body());
  }

  private Optional<Viewer> parse(String body) {
    try {
      JsonNode payload = json.readTree(body);
      String kind = payload.path("kind").asString("");
      if ("guest".equals(kind)) {
        throw new AccountRequired();
      }
      if (!"account".equals(kind)) {
        throw new IdentityUnavailable("identity-svc returned an unknown subject kind", null);
      }
      return Optional.of(new Viewer(UUID.fromString(payload.path("account_id").asString(""))));
    } catch (JacksonException | IllegalArgumentException failure) {
      throw new IdentityUnavailable("identity-svc returned an unreadable subject", failure);
    }
  }

  private static String hash(String token) {
    try {
      var digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
