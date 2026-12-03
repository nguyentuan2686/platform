package dev.platform.identity.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.identity.adapter.in.web.GoogleAuthController.AuthorizationResponse;
import dev.platform.identity.application.AuthorizationStart;
import dev.platform.identity.application.OidcLoginUseCase;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.Site;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Linking Google or Facebook to the logged-in account (decision 5: only with the account's own
 * session; an identity owned by another account is never moved). Unknown provider: 404.
 */
@RestController
public class IdentityLinkController {

  private final OidcLoginUseCase google;
  private final OidcLoginUseCase facebook;
  private final SessionUseCase sessions;

  public IdentityLinkController(
      @Qualifier("googleLogin") OidcLoginUseCase google,
      @Qualifier("facebookLogin") OidcLoginUseCase facebook,
      SessionUseCase sessions) {
    this.google = google;
    this.facebook = facebook;
    this.sessions = sessions;
  }

  public record LinkStartRequest(
      @JsonProperty("redirect_uri") @Size(max = 2048, message = "redirect_uri is too long")
          String redirectUri) {}

  @PostMapping("/me/identities/{provider}/authorization")
  AuthorizationResponse start(
      @PathVariable("provider") String provider,
      @Valid @RequestBody LinkStartRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    OidcLoginUseCase login = of(provider);
    AccountBearer account = AccountBearer.require(sessions, authorization, site);
    AuthorizationStart start =
        login.startLink(
            site, GoogleAuthController.parseRedirect(request.redirectUri()), account.accountId());
    return new AuthorizationResponse(start.authorizationUrl().toString(), start.state());
  }

  @PostMapping("/me/identities/{provider}/callback")
  ResponseEntity<Void> complete(
      @PathVariable("provider") String provider,
      @Valid @RequestBody GoogleCallbackRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    OidcLoginUseCase login = of(provider);
    AccountBearer account = AccountBearer.require(sessions, authorization, site);
    login.completeLink(request.code(), request.state(), account.accountId());
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/me/identities/{provider}")
  ResponseEntity<Void> unlink(
      @PathVariable("provider") String provider,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    OidcLoginUseCase login = of(provider);
    login.unlink(AccountBearer.require(sessions, authorization, site).accountId());
    return ResponseEntity.noContent().build();
  }

  private OidcLoginUseCase of(String provider) {
    return switch (LoginProvider.of(provider).orElseThrow(UnknownProviderException::new)) {
      case GOOGLE -> google;
      case FACEBOOK -> facebook;
    };
  }

  /** A provider path segment we do not know: answered like a missing resource. */
  static final class UnknownProviderException extends RuntimeException {

    UnknownProviderException() {
      super("unknown provider", null, false, false);
    }
  }
}
