package dev.platform.identity.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;

/**
 * {@code display_name}: the account's own name (to prefill Họ tên); personal data, never logged.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MeResponse(
    String kind,
    @JsonProperty("guest_id") UUID guestId,
    @JsonProperty("account_id") UUID accountId,
    @JsonProperty("email_masked") String emailMasked,
    @JsonProperty("display_name") String displayName) {

  static MeResponse guest(UUID guestId) {
    return new MeResponse("guest", guestId, null, null, null);
  }

  static MeResponse account(UUID accountId, String emailMasked) {
    return account(accountId, emailMasked, null);
  }

  static MeResponse account(UUID accountId, String emailMasked, String displayName) {
    return new MeResponse("account", null, accountId, emailMasked, displayName);
  }

  @Override
  public String toString() {
    return "MeResponse[redacted]";
  }
}
