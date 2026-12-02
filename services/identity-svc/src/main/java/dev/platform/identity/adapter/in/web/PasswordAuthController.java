package dev.platform.identity.adapter.in.web;

import dev.platform.identity.adapter.in.web.PasswordBodies.LoginRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.RecoverRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.RecoveredResponse;
import dev.platform.identity.adapter.in.web.PasswordBodies.ResetMailRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.ResetPasswordRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.SignupRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.SignupResponse;
import dev.platform.identity.application.AccountRecoveryUseCase;
import dev.platform.identity.application.PasswordAuthUseCase;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.Site;
import io.opentelemetry.api.OpenTelemetry;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Username/password sign-up and login, the recovery code, the reset mail and email verification.
 * {@code X-Client-Ip} keys the throttles (never stored as such); the optional guest bearer is
 * merged into the account, as for every login.
 */
@RestController
public class PasswordAuthController {

  private final PasswordAuthUseCase passwords;
  private final AccountRecoveryUseCase recovery;
  private final SessionUseCase sessions;
  private final LoginCounter logins;

  public PasswordAuthController(
      PasswordAuthUseCase passwords,
      AccountRecoveryUseCase recovery,
      SessionUseCase sessions,
      ObjectProvider<OpenTelemetry> otel) {
    this.passwords = passwords;
    this.recovery = recovery;
    this.sessions = sessions;
    this.logins = new LoginCounter(otel);
  }

  @PostMapping("/auth/password/signup")
  ResponseEntity<SignupResponse> signup(
      @Valid @RequestBody SignupRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp) {
    PasswordAuthUseCase.Signup signup =
        passwords.signup(
            new PasswordAuthUseCase.SignupCommand(
                request.username(),
                request.password(),
                request.email(),
                request.turnstileToken(),
                guestOf(authorization),
                Optional.ofNullable(clientIp),
                request.langOrDefault()));
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            new SignupResponse(
                signup.login().session().token().value(),
                signup.login().session().subject().id(),
                signup.login().session().expiresAt(),
                true,
                signup.recoveryCode().display(),
                signup.email().id()));
  }

  @PostMapping("/auth/password/login")
  LoginSessionResponse login(
      @Valid @RequestBody LoginRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp) {
    return LoginSessionResponse.of(
        logins.record(
            "password",
            () ->
                passwords.login(
                    new PasswordAuthUseCase.LoginCommand(
                        request.username(),
                        request.password(),
                        request.turnstileToken(),
                        guestOf(authorization),
                        Optional.ofNullable(clientIp)))));
  }

  @PostMapping("/auth/password/recover")
  RecoveredResponse recover(
      @Valid @RequestBody RecoverRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp) {
    AccountRecoveryUseCase.Recovered recovered =
        logins.record(
            "recovery_code",
            () ->
                recovery.recover(
                    new AccountRecoveryUseCase.RecoverCommand(
                        request.username(),
                        request.recoveryCode(),
                        request.newPassword(),
                        request.turnstileToken(),
                        guestOf(authorization),
                        Optional.ofNullable(clientIp))));
    return RecoveredResponse.of(recovered.login(), recovered.recoveryCode().display());
  }

  /** Always 202 with the same body: nothing tells whether the login or its email exists. */
  @PostMapping("/auth/password/reset-requests")
  ResponseEntity<Map<String, String>> requestReset(
      @Valid @RequestBody ResetMailRequest request,
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp) {
    recovery.requestReset(
        request.login(),
        request.langOrDefault(),
        request.turnstileToken(),
        Optional.ofNullable(clientIp));
    return ResponseEntity.accepted().body(Map.of("status", "sent_if_allowed"));
  }

  @PostMapping("/auth/password/resets")
  LoginSessionResponse reset(
      @Valid @RequestBody ResetPasswordRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    return LoginSessionResponse.of(
        recovery.resetPassword(request.token(), request.newPassword(), guestOf(authorization)));
  }

  @PostMapping("/auth/email-verifications/verify")
  ResponseEntity<Void> verifyEmail(@Valid @RequestBody VerifyRequest request) {
    recovery.verifyEmail(request.token());
    return ResponseEntity.noContent().build();
  }

  // Task 4/4b: request site. Logins still open tử vi accounts, so only a tử vi guest is merged.
  private Optional<UUID> guestOf(String authorization) {
    return GuestBearer.of(sessions, authorization, Site.TUVI);
  }
}
