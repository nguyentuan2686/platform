package dev.platform.identity.application;

/** What happened to the verification mail of an email given at sign-up or on the account page. */
public enum EmailVerification {
  NONE("none"),
  SENT("sent"),
  NOT_SENT("not_sent");

  private final String id;

  EmailVerification(String id) {
    this.id = id;
  }

  public String id() {
    return id;
  }
}
