package dev.platform.findsvc.application.port;

public class IdentityUnavailable extends RuntimeException {
  public IdentityUnavailable(String message, Throwable cause) {
    super(message, cause);
  }
}
