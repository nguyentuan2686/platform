package dev.platform.identity.adapter.in.web;

import dev.platform.starter.telemetry.PlatformMeter;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.LongCounter;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Counter {@code identity.login} with {@code method} (password, google, facebook) and {@code
 * result} (ok, failed, throttled). No user attribute.
 */
final class LoginCounter {

  private static final AttributeKey<String> METHOD = AttributeKey.stringKey("method");
  private static final AttributeKey<String> RESULT = AttributeKey.stringKey("result");

  private final LongCounter counter;

  LoginCounter(ObjectProvider<OpenTelemetry> otel) {
    this.counter =
        PlatformMeter.of(otel)
            .counterBuilder("identity.login")
            .setDescription("Login attempts by method and result")
            .build();
  }

  /** Runs the login and records its result; exceptions are recorded and rethrown unchanged. */
  <T> T record(String method, Supplier<T> login) {
    try {
      T result = login.get();
      add(method, "ok");
      return result;
    } catch (dev.platform.identity.application.ThrottledException e) {
      add(method, "throttled");
      throw e;
    } catch (dev.platform.identity.application.UnauthenticatedException e) {
      add(method, "failed");
      throw e;
    }
  }

  private void add(String method, String result) {
    counter.add(1, Attributes.of(METHOD, method, RESULT, result));
  }
}
