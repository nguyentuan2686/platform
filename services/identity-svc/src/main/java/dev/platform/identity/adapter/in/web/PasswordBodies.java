package dev.platform.identity.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.identity.application.LoginMethodsView;
import dev.platform.identity.application.LoginResult;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request and response bodies of the password, recovery and login-method endpoints. Every body that
 * carries a password, code, token or address redacts {@code toString}. Shapes and sizes only are
 * validated here; the rules live in the domain.
 */
public final class PasswordBodies {

  private PasswordBodies() {}

  static final String LANG = "[a-z]{2}";
  static final String LANG_MESSAGE = "must be a two-letter language code";

  public record SignupRequest(
      @NotBlank(message = "username is required") @Size(max = 64, message = "username is too long")
          String username,
      @NotBlank(message = "password is required") @Size(max = 256, message = "password is too long")
          String password,
      @Size(max = 254, message = "email is too long") String email,
      @JsonProperty("turnstile_token") @Size(max = 2048, message = "turnstile_token is too long")
          String turnstileToken,
      @Pattern(regexp = LANG, message = LANG_MESSAGE) String lang) {

    String langOrDefault() {
      return lang == null ? "vi" : lang;
    }

    @Override
    public String toString() {
      return "SignupRequest[redacted]";
    }
  }

  public record LoginRequest(
      @NotBlank(message = "username is required") @Size(max = 64, message = "username is too long")
          String username,
      @NotBlank(message = "password is required") @Size(max = 256, message = "password is too long")
          String password,
      @JsonProperty("turnstile_token") @Size(max = 2048, message = "turnstile_token is too long")
          String turnstileToken) {

    @Override
    public String toString() {
      return "LoginRequest[redacted]";
    }
  }

  public record RecoverRequest(
      @NotBlank(message = "username is required") @Size(max = 64, message = "username is too long")
          String username,
      @JsonProperty("recovery_code")
          @NotBlank(message = "recovery_code is required")
          @Size(max = 64, message = "recovery_code is too long")
          String recoveryCode,
      @JsonProperty("new_password")
          @NotBlank(message = "new_password is required")
          @Size(max = 256, message = "new_password is too long")
          String newPassword,
      @JsonProperty("turnstile_token") @Size(max = 2048, message = "turnstile_token is too long")
          String turnstileToken) {

    @Override
    public String toString() {
      return "RecoverRequest[redacted]";
    }
  }

  public record ResetMailRequest(
      @NotBlank(message = "login is required") @Size(max = 254, message = "login is too long")
          String login,
      @JsonProperty("turnstile_token") @Size(max = 2048, message = "turnstile_token is too long")
          String turnstileToken,
      @Pattern(regexp = LANG, message = LANG_MESSAGE) String lang) {

    String langOrDefault() {
      return lang == null ? "vi" : lang;
    }

    @Override
    public String toString() {
      return "ResetMailRequest[redacted]";
    }
  }

  public record ResetPasswordRequest(
      @NotBlank(message = "token is required") @Size(max = 128, message = "token is too long")
          String token,
      @JsonProperty("new_password")
          @NotBlank(message = "new_password is required")
          @Size(max = 256, message = "new_password is too long")
          String newPassword) {

    @Override
    public String toString() {
      return "ResetPasswordRequest[redacted]";
    }
  }

  public record ChangePasswordRequest(
      @JsonProperty("current_password")
          @NotBlank(message = "current_password is required")
          @Size(max = 256, message = "current_password is too long")
          String currentPassword,
      @JsonProperty("new_password")
          @NotBlank(message = "new_password is required")
          @Size(max = 256, message = "new_password is too long")
          String newPassword) {

    @Override
    public String toString() {
      return "ChangePasswordRequest[redacted]";
    }
  }

  public record CredentialRequest(
      @NotBlank(message = "username is required") @Size(max = 64, message = "username is too long")
          String username,
      @NotBlank(message = "password is required") @Size(max = 256, message = "password is too long")
          String password) {

    @Override
    public String toString() {
      return "CredentialRequest[redacted]";
    }
  }

  public record CurrentPasswordRequest(
      @JsonProperty("current_password")
          @NotBlank(message = "current_password is required")
          @Size(max = 256, message = "current_password is too long")
          String currentPassword) {

    @Override
    public String toString() {
      return "CurrentPasswordRequest[redacted]";
    }
  }

  public record EmailRequest(
      @NotBlank(message = "email is required") @Size(max = 254, message = "email is too long")
          String email,
      @Pattern(regexp = LANG, message = LANG_MESSAGE) String lang) {

    String langOrDefault() {
      return lang == null ? "vi" : lang;
    }

    @Override
    public String toString() {
      return "EmailRequest[redacted]";
    }
  }

  public record SignupResponse(
      @JsonProperty("session_token") String sessionToken,
      @JsonProperty("account_id") UUID accountId,
      @JsonProperty("expires_at") Instant expiresAt,
      boolean created,
      @JsonProperty("recovery_code") String recoveryCode,
      @JsonProperty("email_verification") String emailVerification) {

    @Override
    public String toString() {
      return "SignupResponse[redacted]";
    }
  }

  public record RecoveredResponse(
      @JsonProperty("session_token") String sessionToken,
      @JsonProperty("account_id") UUID accountId,
      @JsonProperty("expires_at") Instant expiresAt,
      boolean created,
      @JsonProperty("recovery_code") String recoveryCode) {

    static RecoveredResponse of(LoginResult login, String code) {
      return new RecoveredResponse(
          login.session().token().value(),
          login.session().subject().id(),
          login.session().expiresAt(),
          login.created(),
          code);
    }

    @Override
    public String toString() {
      return "RecoveredResponse[redacted]";
    }
  }

  public record RecoveryCodeResponse(@JsonProperty("recovery_code") String recoveryCode) {

    @Override
    public String toString() {
      return "RecoveryCodeResponse[redacted]";
    }
  }

  public record EmailVerificationResponse(
      @JsonProperty("email_verification") String emailVerification) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record LoginMethodsResponse(
      String username,
      @JsonProperty("has_password") boolean hasPassword,
      @JsonProperty("email_masked") String emailMasked,
      @JsonProperty("pending_email_masked") String pendingEmailMasked,
      List<Identity> identities,
      @JsonProperty("has_recovery_code") boolean hasRecoveryCode) {

    static LoginMethodsResponse of(LoginMethodsView v) {
      return new LoginMethodsResponse(
          v.username(),
          v.hasPassword(),
          v.emailMasked(),
          v.pendingEmailMasked(),
          v.identities().stream().map(i -> new Identity(i.provider().id(), i.linkedAt())).toList(),
          v.hasRecoveryCode());
    }

    public record Identity(String provider, @JsonProperty("linked_at") Instant linkedAt) {}
  }
}
