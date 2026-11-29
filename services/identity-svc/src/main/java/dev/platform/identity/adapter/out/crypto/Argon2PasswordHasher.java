package dev.platform.identity.adapter.out.crypto;

import dev.platform.identity.application.AuthUnavailableException;
import dev.platform.identity.application.PasswordHasherPort;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

/**
 * Argon2id at the OWASP minimum (m = 19 MiB, t = 2, p = 1; 16-byte salt, 32-byte hash). At most
 * {@code permits} hashes run at once (each holds 19 MiB, so 4 stay under 80 MiB of a 512 MiB pod);
 * a caller that waits longer than {@code wait} gets 503.
 */
public final class Argon2PasswordHasher implements PasswordHasherPort {

  static final int SALT_BYTES = 16;
  static final int HASH_BYTES = 32;
  static final int PARALLELISM = 1;
  static final int MEMORY_KIB = 19 * 1024;
  static final int ITERATIONS = 2;

  private final Argon2PasswordEncoder encoder;
  private final Semaphore slots;
  private final Duration wait;
  private final String dummyHash;

  public Argon2PasswordHasher(int permits, Duration wait) {
    this(
        new Argon2PasswordEncoder(SALT_BYTES, HASH_BYTES, PARALLELISM, MEMORY_KIB, ITERATIONS),
        permits,
        wait);
  }

  /** For tests: cheaper parameters. */
  Argon2PasswordHasher(Argon2PasswordEncoder encoder, int permits, Duration wait) {
    this.encoder = encoder;
    this.slots = new Semaphore(permits, true);
    this.wait = wait;
    this.dummyHash = encoder.encode("identity-svc dummy password for timing");
  }

  @Override
  public String hash(String password) {
    return guarded(() -> encoder.encode(password));
  }

  @Override
  public boolean matches(String password, String hash) {
    return guarded(() -> encoder.matches(password, hash));
  }

  @Override
  public void burn(String password) {
    guarded(() -> encoder.matches(password, dummyHash));
  }

  private <T> T guarded(java.util.function.Supplier<T> work) {
    boolean acquired;
    try {
      acquired = slots.tryAcquire(wait.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AuthUnavailableException("password hashing interrupted", e);
    }
    if (!acquired) {
      throw new AuthUnavailableException("password hashing is busy", null);
    }
    try {
      return work.get();
    } finally {
      slots.release();
    }
  }
}
