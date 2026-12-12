package dev.platform.findsvc.domain.profile;

/** A profile that may not exist; {@code reason} is the machine-readable API reason. */
public class ProfileRejected extends RuntimeException {

  public static final String UNDER_16 = "under_16";
  public static final String INVALID_BIRTH_YEAR = "invalid_birth_year";
  public static final String CONSENT_REQUIRED = "consent_required";

  private final String reason;

  public ProfileRejected(String reason) {
    super(reason);
    this.reason = reason;
  }

  public String reason() {
    return reason;
  }
}
