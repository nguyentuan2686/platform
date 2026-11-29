package dev.platform.identity.application;

/** The bot check token is missing or was rejected. */
public class HumanCheckFailedException extends RuntimeException {

  public HumanCheckFailedException() {
    super("challenge failed", null, false, false);
  }
}
