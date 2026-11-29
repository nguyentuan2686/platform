package dev.platform.identity.domain;

/** A username, password or recovery code is not acceptable. The message never echoes the value. */
public class CredentialValidationException extends RuntimeException {

  private final String field;

  public CredentialValidationException(String field, String message) {
    super(message, null, false, false);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
