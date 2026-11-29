package dev.platform.identity.application;

/** A login dependency is busy or unreachable (password hashing slots, the bot check): 503. */
public class AuthUnavailableException extends RuntimeException {

  public AuthUnavailableException(String message, Throwable cause) {
    super(message, cause, false, false);
  }
}
