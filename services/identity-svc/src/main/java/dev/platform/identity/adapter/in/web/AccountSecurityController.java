package dev.platform.identity.adapter.in.web;

import dev.platform.identity.adapter.in.web.PasswordBodies.ChangePasswordRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.CredentialRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.CurrentPasswordRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.EmailRequest;
import dev.platform.identity.adapter.in.web.PasswordBodies.EmailVerificationResponse;
import dev.platform.identity.adapter.in.web.PasswordBodies.LoginMethodsResponse;
import dev.platform.identity.adapter.in.web.PasswordBodies.RecoveryCodeResponse;
import dev.platform.identity.application.AccountRecoveryUseCase;
import dev.platform.identity.application.PasswordAuthUseCase;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.Site;
import jakarta.validation.Valid;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** The login methods of the logged-in account (account bearer required, 403 for a guest). */
@RestController
public class AccountSecurityController {

  private final PasswordAuthUseCase passwords;
  private final AccountRecoveryUseCase recovery;
  private final SessionUseCase sessions;

  public AccountSecurityController(
      PasswordAuthUseCase passwords, AccountRecoveryUseCase recovery, SessionUseCase sessions) {
    this.passwords = passwords;
    this.recovery = recovery;
    this.sessions = sessions;
  }

  @GetMapping("/me/login-methods")
  LoginMethodsResponse loginMethods(
      @RequestHeader(value = "Authorization", required = false) String authorization, Site site) {
    return LoginMethodsResponse.of(
        passwords.loginMethods(AccountBearer.require(sessions, authorization, site).accountId()));
  }

  @PostMapping("/me/password")
  ResponseEntity<Void> changePassword(
      @Valid @RequestBody ChangePasswordRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    AccountBearer account = AccountBearer.require(sessions, authorization, site);
    passwords.changePassword(
        account.accountId(),
        account.tokenSha256(),
        request.currentPassword(),
        request.newPassword());
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/me/credential")
  ResponseEntity<RecoveryCodeResponse> addCredential(
      @Valid @RequestBody CredentialRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    AccountBearer account = AccountBearer.require(sessions, authorization, site);
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            new RecoveryCodeResponse(
                passwords
                    .addCredential(account.accountId(), request.username(), request.password())
                    .display()));
  }

  @PostMapping("/me/recovery-code")
  RecoveryCodeResponse regenerateRecoveryCode(
      @Valid @RequestBody CurrentPasswordRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    AccountBearer account = AccountBearer.require(sessions, authorization, site);
    return new RecoveryCodeResponse(
        passwords.regenerateRecoveryCode(account.accountId(), request.currentPassword()).display());
  }

  @PutMapping("/me/email")
  ResponseEntity<EmailVerificationResponse> changeEmail(
      @Valid @RequestBody EmailRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site,
      @RequestHeader(value = AuthController.CLIENT_IP_HEADER, required = false) String clientIp) {
    AccountBearer account = AccountBearer.require(sessions, authorization, site);
    return ResponseEntity.accepted()
        .body(
            new EmailVerificationResponse(
                recovery
                    .changeEmail(
                        site,
                        account.accountId(),
                        request.email(),
                        request.langOrDefault(),
                        Optional.ofNullable(clientIp))
                    .id()));
  }
}
