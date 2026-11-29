package dev.platform.identity.application;

/** A login-method change that cannot be made; {@code reason} is the problem's machine reason. */
public class LoginMethodConflictException extends RuntimeException {

  public enum Reason {
    USERNAME_TAKEN("username_taken"),
    CREDENTIAL_EXISTS("credential_exists"),
    NO_CREDENTIAL("no_credential"),
    EMAIL_IN_USE("email_in_use"),
    IDENTITY_IN_USE("identity_in_use"),
    PROVIDER_ALREADY_LINKED("provider_already_linked"),
    LAST_LOGIN_METHOD("last_login_method");

    private final String id;

    Reason(String id) {
      this.id = id;
    }

    public String id() {
      return id;
    }
  }

  private final Reason reason;

  public LoginMethodConflictException(Reason reason) {
    super("login method conflict: " + reason.id(), null, false, false);
    this.reason = reason;
  }

  public Reason reason() {
    return reason;
  }
}
