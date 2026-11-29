package dev.platform.identity.application;

/** The current password given to change a setting of a logged-in account is wrong. */
public class WrongPasswordException extends RuntimeException {

  public WrongPasswordException() {
    super("current password is incorrect", null, false, false);
  }
}
