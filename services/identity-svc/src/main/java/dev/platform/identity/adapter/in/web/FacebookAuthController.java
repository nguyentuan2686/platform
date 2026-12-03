package dev.platform.identity.adapter.in.web;

import dev.platform.identity.adapter.in.web.GoogleAuthController.AuthorizationResponse;
import dev.platform.identity.application.AuthorizationStart;
import dev.platform.identity.application.OidcLoginUseCase;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.Site;
import io.opentelemetry.api.OpenTelemetry;
import jakarta.validation.Valid;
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
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    AuthorizationStart start =
        facebook.start(
            site,
            GoogleAuthController.parseRedirect(redirectUri),
            GuestBearer.of(sessions, authorization, site));
    return new AuthorizationResponse(start.authorizationUrl().toString(), start.state());
  }

  @PostMapping("/auth/facebook/callback")
  LoginSessionResponse callback(
      @Valid @RequestBody GoogleCallbackRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization) {
    return LoginSessionResponse.of(
        logins.record(
            "facebook",
            () ->
                facebook.callback(
                    request.code(),
                    request.state(),
                    site -> GuestBearer.of(sessions, authorization, site))));
  }
}
