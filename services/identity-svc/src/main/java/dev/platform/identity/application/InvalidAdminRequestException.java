package dev.platform.identity.application;

/**
 * An admin or page-view request broke a rule: a 400 on {@code field} with a fixed message, never
 * the offending value.
 */
public class InvalidAdminRequestException extends RuntimeException {

  private final String field;

  public InvalidAdminRequestException(String field, String message) {
    super(message, null, false, false);
    this.field = field;
  }

  public String field() {
    return field;
  }
}
