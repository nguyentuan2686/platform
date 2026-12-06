package dev.platform.identity.application;

public final class InvalidCreditTopicException extends RuntimeException {
  public InvalidCreditTopicException() {
    super("topic is not available for this site's readings");
  }
}
