package dev.platform.identity.adapter.out.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.application.AuthUnavailableException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

class Argon2PasswordHasherTest {

  @Test
  void production_parameters_are_argon2id_19_mib_t2_p1() {
    Argon2PasswordHasher hasher = new Argon2PasswordHasher(1, Duration.ofSeconds(5));

    String hash = hasher.hash("ngựa-ô-chạy-xa");

    assertThat(hash).startsWith("$argon2id$v=19$m=19456,t=2,p=1$").doesNotContain("ngựa");
    assertThat(hasher.matches("ngựa-ô-chạy-xa", hash)).isTrue();
    assertThat(hasher.matches("ngựa-ô-chạy-xb", hash)).isFalse();
    assertThat(hasher.hash("ngựa-ô-chạy-xa")).isNotEqualTo(hash); // salted
    hasher.burn("anything");
  }

  @Test
  void a_full_hashing_pool_answers_busy_instead_of_queueing_forever() throws Exception {
    CountDownLatch inside = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Argon2PasswordEncoder slow =
        new Argon2PasswordEncoder(16, 32, 1, 8, 1) {
          @Override
          protected boolean matchesNonNull(String raw, String encoded) {
            if ("block".equals(raw)) {
              inside.countDown();
              try {
                release.await();
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
            }
            return super.matchesNonNull(raw, encoded);
          }
        };
    Argon2PasswordHasher hasher = new Argon2PasswordHasher(slow, 1, Duration.ofMillis(100));
    String hash = hasher.hash("x");
    AtomicReference<Throwable> failure = new AtomicReference<>();
    Thread holder =
        new Thread(
            () -> {
              try {
                hasher.matches("block", hash);
              } catch (RuntimeException e) {
                failure.set(e);
              }
            });
    holder.start();
    inside.await();

    assertThatThrownBy(() -> hasher.matches("x", hash))
        .isInstanceOf(AuthUnavailableException.class);

    release.countDown();
    holder.join();
    assertThat(failure.get()).isNull();
    assertThat(hasher.matches("x", hash)).isTrue();
  }
}
