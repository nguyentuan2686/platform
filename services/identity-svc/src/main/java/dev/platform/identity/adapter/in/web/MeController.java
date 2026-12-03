package dev.platform.identity.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {

  private final SessionUseCase sessions;

  public MeController(SessionUseCase sessions) {
    this.sessions = sessions;
  }

  @GetMapping("/me")
  MeResponse me(
      @RequestHeader(value = "Authorization", required = false) String authorization, Site site) {
    Subject subject = sessions.resolve(Bearer.require(authorization), site);
    return switch (subject) {
      case Subject.Guest g -> MeResponse.guest(g.id());
      case Subject.Account a ->
          MeResponse.account(
              a.id(),
              sessions.accountEmail(a.id()).map(Email::masked).orElse(null),
              sessions.accountDisplayName(a.id()).orElse(null),
              sessions.accountUsername(a.id()).orElse(null));
    };
  }

  public record DisplayNameRequest(
      @JsonProperty("display_name") @Size(max = 200, message = "display_name is too long")
          String displayName) {

    @Override
    public String toString() {
      return "DisplayNameRequest[redacted]";
    }
  }

  /**
   * The account's own name (Họ tên); blank clears it. Never overwritten by a later provider login.
   */
  @PutMapping("/me/display-name")
  ResponseEntity<Void> displayName(
      @Valid @RequestBody DisplayNameRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    sessions.updateDisplayName(
        AccountBearer.require(sessions, authorization, site).accountId(), request.displayName());
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/sessions/current")
  ResponseEntity<Void> logout(
      @RequestHeader(value = "Authorization", required = false) String authorization, Site site) {
    String token = Bearer.require(authorization);
    sessions.resolve(token, site);
    sessions.revoke(token);
    return ResponseEntity.noContent().build();
  }
}
