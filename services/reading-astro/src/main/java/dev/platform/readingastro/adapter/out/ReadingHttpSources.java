package dev.platform.readingastro.adapter.out;

import static dev.platform.readingastro.application.ReadingSources.Failure.Kind.INVALID_INPUT;
import static dev.platform.readingastro.application.ReadingSources.Failure.Kind.MISSING_PROFILE;
import static dev.platform.readingastro.application.ReadingSources.Failure.Kind.UNAUTHORIZED;
import static dev.platform.readingastro.application.ReadingSources.Failure.Kind.UNAVAILABLE;

import dev.platform.reading.core.application.qa.ConsumeOutcome;
import dev.platform.reading.core.application.qa.IdentityPort;
import dev.platform.reading.core.application.qa.IdentitySubject;
import dev.platform.reading.core.application.qa.RefundOutcome;
import dev.platform.reading.core.application.qa.UnauthenticatedException;
import dev.platform.readingastro.application.ReadingSources.Birth;
import dev.platform.readingastro.application.ReadingSources.Charts;
import dev.platform.readingastro.application.ReadingSources.Failure;
import dev.platform.readingastro.application.ReadingSources.Profiles;
import dev.platform.readingastro.domain.AstroFacts;
import dev.platform.readingastro.domain.AstroFacts.Aspect;
import dev.platform.readingastro.domain.AstroFacts.Body;
import dev.platform.readingastro.domain.AstroFacts.Ingress;
import dev.platform.readingastro.domain.AstroFacts.Moon;
import dev.platform.readingastro.domain.AstroFacts.Natal;
import dev.platform.readingastro.domain.AstroFacts.Transits;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class ReadingHttpSources implements Profiles, Charts, IdentityPort {
  private static final Duration TIMEOUT = Duration.ofSeconds(3);
  private static final List<String> HOUSE_SYSTEMS = List.of("placidus", "whole-sign", "equal");
  private static final Set<String> OTHER_POINTS = Set.of("Asc", "MC", "Pluto", "Chiron");

  private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
  private final JsonMapper json;
  private final URI identity;
  private final URI engine;
  private final String internalToken;

  public ReadingHttpSources(JsonMapper json, String identity, String engine, String internalToken) {
    this.json = json;
    this.identity = URI.create(identity);
    this.engine = URI.create(engine);
    this.internalToken = internalToken;
  }

  @Override
  public Birth load(String authorization) {
    var response =
        send(
            identityRequest("/me/astro-profile")
                .header("Authorization", authorization)
                .GET()
                .build());
    switch (response.statusCode()) {
      case 401, 403 -> throw new Failure(UNAUTHORIZED);
      case 404 -> throw new Failure(MISSING_PROFILE);
      default -> {
        var payload = body(response);
        var birth = payload.path("birth");
        String localBirth = text(birth, "birth");
        require(localBirth.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}"));
        return new Birth(
            localBirth,
            text(birth, "zone"),
            number(birth, "lat", -90, 90),
            number(birth, "lon", -180, 180),
            bool(birth, "timeKnown"),
            oneOf(payload, "houseSystem", HOUSE_SYSTEMS));
      }
    }
  }

  @Override
  public IdentitySubject whoAmI(String bearer) {
    var response =
        send(identityRequest("/me").header("Authorization", "Bearer " + bearer).GET().build());
    if (response.statusCode() == 401 || response.statusCode() == 403) {
      throw new UnauthenticatedException();
    }
    var payload = body(response);
    String kind = oneOf(payload, "kind", List.of("guest", "account"));
    try {
      return new IdentitySubject(kind, UUID.fromString(text(payload, kind + "_id")));
    } catch (IllegalArgumentException failure) {
      throw new Failure(UNAVAILABLE);
    }
  }

  @Override
  public ConsumeOutcome consume(UUID accountId, UUID readingId, String topicKey) {
    var response =
        credit(
            "/internal/credits/consume",
            Map.of(
                "account_id",
                accountId.toString(),
                "reading_id",
                readingId.toString(),
                "topic",
                topicKey));
    if (response.statusCode() == 409) {
      return new ConsumeOutcome.Refused(text(parseBody(response), "reason"));
    }
    return new ConsumeOutcome.Charged(text(body(response), "source"));
  }

  @Override
  public RefundOutcome refund(UUID readingId) {
    var response = credit("/internal/credits/refund", Map.of("reading_id", readingId.toString()));
    if (response.statusCode() == 404) {
      return RefundOutcome.NOT_CHARGED;
    }
    body(response);
    return RefundOutcome.REFUNDED;
  }

  private HttpRequest.Builder identityRequest(String path) {
    return request(identity.resolve(path))
        .header("X-Internal-Token", internalToken)
        .header("X-Site", "astro");
  }

  private HttpResponse<String> credit(String path, Map<String, String> payload) {
    return send(
        identityRequest(path)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)))
            .build());
  }

  @Override
  public Natal natal(Birth birth) {
    var payload = post("/astro/chart", birth);
    String requestedSystem = oneOf(payload, "houseSystem", HOUSE_SYSTEMS);
    boolean known = bool(payload, "timeKnown");
    require(known == birth.timeKnown());
    String fallback =
        payload.has("houseFallback")
            ? oneOf(payload, "houseFallback", List.of("whole-sign"))
            : null;
    require(requestedSystem.equals(birth.houseSystem()));
    // The engine preserves the requested system and reports the system in use separately.
    String houseSystem = fallback == null ? requestedSystem : fallback;
    require(
        text(payload, "school")
            .equals("tropical;houses=" + houseSystem + ";node=true;aspects=ptolemaic-v1"));
    var angles = payload.path("angles");
    var bodies =
        array(
            payload,
            "bodies",
            item -> {
              String key = point(item, "key");
              require(!key.equals("Asc") && !key.equals("MC"));
              return new Body(
                  key, oneOf(item, "sign", AstroFacts.SIGNS), known ? house(item) : null);
            });
    var keys = bodies.stream().map(Body::key).toList();
    require(
        keys.containsAll(List.of("Sun", "Moon"))
            && keys.stream().distinct().count() == keys.size());
    return new Natal(
        known,
        bool(payload, "moonSignUncertain"),
        houseSystem,
        fallback,
        bodies,
        known ? oneOf(angles.path("asc"), "sign", AstroFacts.SIGNS) : null,
        known ? oneOf(angles.path("mc"), "sign", AstroFacts.SIGNS) : null,
        array(payload, "aspects", ReadingHttpSources::aspect));
  }

  @Override
  public Transits transits(Birth birth, LocalDate date, String viewerZone) {
    var payload =
        post(
            "/astro/transits",
            Map.of("natal", birth, "date", date.toString(), "viewerZone", viewerZone));
    require(text(payload, "date").equals(date.toString()));
    var moon = payload.path("moon");
    String basis = birth.timeKnown() ? "natal" : "solar";
    require(text(moon, "houseBasis").equals(basis));
    double degrees = number(moon, "deg", 0, 30);
    require(degrees < 30);
    return new Transits(
        new Moon(
            oneOf(moon, "sign", AstroFacts.SIGNS),
            degrees,
            house(moon),
            basis,
            oneOf(moon, "phase", AstroFacts.PHASES)),
        payload.has("moonIngress") ? ingress(payload.path("moonIngress")) : null,
        array(payload, "aspects", ReadingHttpSources::aspect));
  }

  private JsonNode post(String path, Object value) {
    var response =
        send(
            request(engine.resolve(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(value)))
                .build());
    if (response.statusCode() == 400) {
      throw new Failure(INVALID_INPUT);
    }
    return body(response);
  }

  private HttpRequest.Builder request(URI uri) {
    return HttpRequest.newBuilder(uri).timeout(TIMEOUT).header("Accept", "application/json");
  }

  private HttpResponse<String> send(HttpRequest request) {
    try {
      return client.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new Failure(UNAVAILABLE);
    } catch (IOException e) {
      throw new Failure(UNAVAILABLE);
    }
  }

  private JsonNode body(HttpResponse<String> response) {
    require(response.statusCode() == 200);
    return parseBody(response);
  }

  private JsonNode parseBody(HttpResponse<String> response) {
    try {
      var result = json.readTree(response.body());
      require(result != null && result.isObject());
      return result;
    } catch (JacksonException e) {
      throw new Failure(UNAVAILABLE);
    }
  }

  private static Ingress ingress(JsonNode value) {
    String time = text(value, "at");
    require(time.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"));
    return new Ingress(time, oneOf(value, "sign", AstroFacts.SIGNS));
  }

  private static Aspect aspect(JsonNode value) {
    return new Aspect(
        point(value, "a"), point(value, "b"), oneOf(value, "type", AstroFacts.ASPECTS));
  }

  private static String point(JsonNode value, String key) {
    String point = text(value, key);
    require(AstroFacts.PLANETS.contains(point) || OTHER_POINTS.contains(point));
    return point;
  }

  private static int house(JsonNode value) {
    require(value.path("house").isIntegralNumber());
    return (int) number(value, "house", 1, 12);
  }

  private static double number(JsonNode value, String key, double min, double max) {
    var field = value.path(key);
    double result = field.asDouble(Double.NaN);
    require(field.isNumber() && result >= min && result <= max);
    return result;
  }

  private static boolean bool(JsonNode value, String key) {
    var field = value.path(key);
    require(field.isBoolean());
    return field.asBoolean();
  }

  private static String text(JsonNode value, String key) {
    var field = value.path(key);
    String result = field.asString("");
    require(field.isString() && !result.isBlank());
    return result;
  }

  private static String oneOf(JsonNode value, String key, List<String> allowed) {
    var result = text(value, key);
    require(allowed.contains(result));
    return result;
  }

  private static <T> List<T> array(JsonNode value, String key, Function<JsonNode, T> read) {
    var field = value.path(key);
    require(field.isArray());
    var result = new ArrayList<T>(field.size());
    field.forEach(item -> result.add(read.apply(item)));
    return List.copyOf(result);
  }

  private static void require(boolean valid) {
    if (!valid) {
      throw new Failure(UNAVAILABLE);
    }
  }
}
