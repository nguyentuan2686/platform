package dev.platform.findsvc.application;

/** A post action the caller may not take now; {@code reason} is the API reason. */
public class PostRefused extends RuntimeException {

  public enum Kind {
    NOT_FOUND,
    FORBIDDEN,
    CONFLICT,
    UNPROCESSABLE,
    RATE_LIMITED
  }

  private final Kind kind;
  private final String reason;

  public PostRefused(Kind kind, String reason) {
    super(reason);
    this.kind = kind;
    this.reason = reason;
  }

  public Kind kind() {
    return kind;
  }

  public String reason() {
    return reason;
  }
}
