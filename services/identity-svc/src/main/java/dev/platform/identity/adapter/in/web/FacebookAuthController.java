package dev.platform.identity.adapter.in.web;

import dev.platform.identity.adapter.in.web.GoogleAuthController.AuthorizationResponse;
import dev.platform.identity.application.AuthorizationStart;
import dev.platform.identity.application.OidcLoginUseCase;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.Site;
import io.opentelemetry.api.OpenTelemetry;
import jakarta.validation.Valid;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Facebook login: the same shapes as Google's endpoints. 503 while the app is not configured. */
@RestController
public class FacebookAuthController {

  private final OidcLoginUseCase facebook;
  private final SessionUseCase sessions;
  private final LoginCounter logins;

  public FacebookAuthController(
      @Qualifier("facebookLogin") OidcLoginUseCase facebook,
      SessionUseCase sessions,
      ObjectProvider<OpenTelemetry> otel) {
    this.facebook = facebook;
    this.sessions = sessions;
    this.logins = new LoginCounter(otel);
  }

  @GetMapping("/auth/facebook/authorization")
  AuthorizationResponse authorization(
      @RequestParam(name = "redirect_uri", required = false) String redirectUri,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    AuthorizationStart start =
        facebook.start(GoogleAuthController.parseRedirect(redirectUri), guestOf(authorization));
    return new AuthorizationResponse(start.authorizationUrl().toString(), start.state());
  }

  @PostMapping("/auth/facebook/callback")
  LoginSessionResponse callback(
      @Valid @RequestBody GoogleCallbackRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    return LoginSessionResponse.of(
        logins.record(
            "facebook",
            () -> facebook.callback(request.code(), request.state(), guestOf(authorization))));
  }

  // Task 4/4b: request site. Logins still open tử vi accounts, so only a tử vi guest is merged.
  private Optional<UUID> guestOf(String authorization) {
    return GuestBearer.of(sessions, authorization, Site.TUVI);
  }
}
