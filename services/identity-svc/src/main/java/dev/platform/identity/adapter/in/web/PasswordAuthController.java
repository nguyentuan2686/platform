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
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp,
      Site site) {
    PasswordAuthUseCase.Signup signup =
        passwords.signup(
            new PasswordAuthUseCase.SignupCommand(
                site,
                request.username(),
                request.password(),
                request.email(),
                request.turnstileToken(),
                guestOf(authorization, site),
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
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp,
      Site site) {
    return LoginSessionResponse.of(
        logins.record(
            "password",
            () ->
                passwords.login(
                    new PasswordAuthUseCase.LoginCommand(
                        site,
                        request.username(),
                        request.password(),
                        request.turnstileToken(),
                        guestOf(authorization, site),
                        Optional.ofNullable(clientIp)))));
  }

  @PostMapping("/auth/password/recover")
  RecoveredResponse recover(
      @Valid @RequestBody RecoverRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp,
      Site site) {
    AccountRecoveryUseCase.Recovered recovered =
        logins.record(
            "recovery_code",
            () ->
                recovery.recover(
                    new AccountRecoveryUseCase.RecoverCommand(
                        site,
                        request.username(),
                        request.recoveryCode(),
                        request.newPassword(),
                        request.turnstileToken(),
                        guestOf(authorization, site),
                        Optional.ofNullable(clientIp))));
    return RecoveredResponse.of(recovered.login(), recovered.recoveryCode().display());
  }

  /** Always 202 with the same body: nothing tells whether the login or its email exists. */
  @PostMapping("/auth/password/reset-requests")
  ResponseEntity<Map<String, String>> requestReset(
      @Valid @RequestBody ResetMailRequest request,
      Site site,
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp) {
    recovery.requestReset(
        site,
        request.login(),
        request.langOrDefault(),
        request.turnstileToken(),
        Optional.ofNullable(clientIp));
    return ResponseEntity.accepted().body(Map.of("status", "sent_if_allowed"));
  }

  @PostMapping("/auth/password/resets")
  LoginSessionResponse reset(
      @Valid @RequestBody ResetPasswordRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    return LoginSessionResponse.of(
        recovery.resetPassword(
            site, request.token(), request.newPassword(), guestOf(authorization, site)));
  }

  @PostMapping("/auth/email-verifications/verify")
  ResponseEntity<Void> verifyEmail(@Valid @RequestBody VerifyRequest request, Site site) {
    recovery.verifyEmail(site, request.token());
    return ResponseEntity.noContent().build();
  }

  /** Only a guest of the given site is merged (another site's guest token is no guest there). */
  private Optional<UUID> guestOf(String authorization, Site site) {
    return GuestBearer.of(sessions, authorization, site);
  }
}
