package dev.platform.identity.application;

/**
 * Slow password hashing (Argon2id). Each method throws {@link AuthUnavailableException} when too
 * many hashes are already running. Passwords are never logged.
 */
public interface PasswordHasherPort {

  String hash(String password);

  boolean matches(String password, String hash);

  /** Verifies against a fixed dummy hash, so an unknown username costs the same as a known one. */
  void burn(String password);
}
