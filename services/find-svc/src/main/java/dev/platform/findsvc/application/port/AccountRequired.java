package dev.platform.findsvc.application.port;

/** The caller holds a guest session; find needs an account. */
public class AccountRequired extends RuntimeException {
  public AccountRequired() {
    super("account required");
  }
}
