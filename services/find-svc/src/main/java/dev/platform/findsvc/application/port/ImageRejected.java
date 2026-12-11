package dev.platform.findsvc.application.port;

/** An uploaded file that cannot become a post image: too_large, unsupported_type or unreadable. */
public class ImageRejected extends RuntimeException {

  private final String reason;

  public ImageRejected(String reason) {
    super(reason);
    this.reason = reason;
  }

  public String reason() {
    return reason;
  }
}
