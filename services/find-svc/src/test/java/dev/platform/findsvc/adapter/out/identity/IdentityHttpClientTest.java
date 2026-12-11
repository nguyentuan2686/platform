package dev.platform.findsvc.adapter.out.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import dev.platform.findsvc.application.port.AccountRequired;
import dev.platform.findsvc.application.port.IdentityUnavailable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class IdentityHttpClientTest {

  private static final UUID ACCOUNT = UUID.randomUUID();

  private HttpServer server;
  private final AtomicInteger status = new AtomicInteger(200);
  private final AtomicReference<String> body = new AtomicReference<>("");
  private final AtomicInteger calls = new AtomicInteger();
  private final CopyOnWriteArrayList<String> headers = new CopyOnWriteArrayList<>();

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/me",
        exchange -> {
          calls.incrementAndGet();
          headers.add(
              exchange.getRequestURI().getPath()
                  + "|"
                  + exchange.getRequestHeaders().getFirst("X-Site")
                  + "|"
                  + exchange.getRequestHeaders().getFirst("X-Internal-Token")
                  + "|"
                  + exchange.getRequestHeaders().getFirst("Authorization"));
          byte[] payload = body.get().getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(status.get(), payload.length == 0 ? -1 : payload.length);
          if (payload.length > 0) {
            exchange.getResponseBody().write(payload);
          }
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private IdentityHttpClient client(Clock clock) {
    return new IdentityHttpClient(
        JsonMapper.shared(),
        "http://127.0.0.1:" + server.getAddress().getPort(),
        "internal-secret",
        clock);
  }

  private IdentityHttpClient client() {
    return client(Clock.systemUTC());
  }

  @Test
  void account_resolves_to_a_viewer_and_sends_site_find() {
    body.set("{\"kind\":\"account\",\"account_id\":\"" + ACCOUNT + "\"}");

    var viewer = client().resolve("tok");

    assertThat(viewer).hasValueSatisfying(v -> assertThat(v.accountId()).isEqualTo(ACCOUNT));
    assertThat(headers).containsExactly("/me|find|internal-secret|Bearer tok");
  }

  @Test
  void guest_is_account_required() {
    body.set("{\"kind\":\"guest\",\"guest_id\":\"" + UUID.randomUUID() + "\"}");

    assertThatThrownBy(() -> client().resolve("tok")).isInstanceOf(AccountRequired.class);
  }

  @Test
  void unauthorized_is_empty() {
    status.set(401);
    body.set("{\"status\":401}");

    assertThat(client().resolve("tok")).isEmpty();
  }

  @Test
  void forbidden_is_a_fault_not_unauthenticated_and_is_not_cached() {
    status.set(403);
    body.set("{}");
    var client = client();

    assertThatThrownBy(() -> client.resolve("tok")).isInstanceOf(IdentityUnavailable.class);
    assertThatThrownBy(() -> client.resolve("tok")).isInstanceOf(IdentityUnavailable.class);
    assertThat(calls).hasValue(2);
  }

  @Test
  void server_error_is_unavailable() {
    status.set(500);
    body.set("{}");

    assertThatThrownBy(() -> client().resolve("tok")).isInstanceOf(IdentityUnavailable.class);
  }

  @Test
  void unreachable_identity_is_unavailable() {
    server.stop(0);

    assertThatThrownBy(() -> client().resolve("tok")).isInstanceOf(IdentityUnavailable.class);
  }

  @Test
  void malformed_body_is_unavailable() {
    body.set("not json");

    assertThatThrownBy(() -> client().resolve("tok")).isInstanceOf(IdentityUnavailable.class);
  }

  @Test
  void positive_results_are_cached_for_30_seconds_by_token() {
    body.set("{\"kind\":\"account\",\"account_id\":\"" + ACCOUNT + "\"}");
    var clock = new MutableClock();
    var client = client(clock);

    client.resolve("tok");
    client.resolve("tok");
    assertThat(calls).hasValue(1);

    client.resolve("other");
    assertThat(calls).hasValue(2);

    clock.advance(Duration.ofSeconds(31));
    client.resolve("tok");
    assertThat(calls).hasValue(3);
  }

  @Test
  void failures_are_not_cached() {
    status.set(401);
    var client = client();

    client.resolve("tok");
    client.resolve("tok");

    assertThat(calls).hasValue(2);
  }

  private static final class MutableClock extends Clock {
    private Instant now = Instant.parse("2026-12-12T00:00:00Z");

    void advance(Duration d) {
      now = now.plus(d);
    }

    @Override
    public java.time.ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
