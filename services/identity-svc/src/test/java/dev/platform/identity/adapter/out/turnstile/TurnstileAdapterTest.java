package dev.platform.identity.adapter.out.turnstile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.application.AuthUnavailableException;
import dev.platform.identity.application.HumanCheckFailedException;
import dev.platform.identity.support.FakeHttp;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TurnstileAdapterTest {

  FakeHttp cloudflare = new FakeHttp();

  @AfterEach
  void stop() {
    cloudflare.close();
  }

  private TurnstileAdapter adapter(String secret) {
    return new TurnstileAdapter(secret, cloudflare.uri("/siteverify"));
  }

  @Test
  void a_good_token_passes_and_sends_secret_token_and_ip() {
    cloudflare.answer("/siteverify", 200, "{\"success\":true}");

    adapter("s3cret").verify("tok-1", Optional.of("203.0.113.7"));

    assertThat(cloudflare.requests).hasSize(1);
    assertThat(cloudflare.requests.get(0).body())
        .isEqualTo("secret=s3cret&response=tok-1&remoteip=203.0.113.7");
  }

  @Test
  void a_rejected_missing_or_oversized_token_fails() {
    cloudflare.answer("/siteverify", 200, "{\"success\":false,\"error-codes\":[\"invalid\"]}");
    TurnstileAdapter check = adapter("s3cret");

    assertThatThrownBy(() -> check.verify("bad", Optional.empty()))
        .isInstanceOf(HumanCheckFailedException.class);
    assertThatThrownBy(() -> check.verify(null, Optional.empty()))
        .isInstanceOf(HumanCheckFailedException.class);
    assertThatThrownBy(() -> check.verify("x".repeat(2049), Optional.empty()))
        .isInstanceOf(HumanCheckFailedException.class);
    assertThat(cloudflare.requests).hasSize(1);
  }

  @Test
  void cloudflare_trouble_is_unavailable() {
    cloudflare.answer("/siteverify", 500, "{}");
    assertThatThrownBy(() -> adapter("s3cret").verify("t", Optional.empty()))
        .isInstanceOf(AuthUnavailableException.class);
    cloudflare.answer("/siteverify", 200, "not json");
    assertThatThrownBy(() -> adapter("s3cret").verify("t", Optional.empty()))
        .isInstanceOf(AuthUnavailableException.class);
    TurnstileAdapter closed =
        new TurnstileAdapter("s3cret", java.net.URI.create("http://127.0.0.1:1/siteverify"));
    assertThatThrownBy(() -> closed.verify("t", Optional.empty()))
        .isInstanceOf(AuthUnavailableException.class);
  }

  @Test
  void without_a_secret_the_check_is_disabled_and_passes() {
    TurnstileAdapter off = adapter(" ");

    assertThat(off.enabled()).isFalse();
    off.verify(null, Optional.empty());
    assertThat(adapter(null).enabled()).isFalse();
    assertThat(cloudflare.requests).isEmpty();
  }
}
