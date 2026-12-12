package dev.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import dev.platform.identity.adapter.in.web.AccountSecurityController;
import dev.platform.identity.adapter.in.web.AdminStatsController;
import dev.platform.identity.adapter.in.web.AstroProfileController;
import dev.platform.identity.adapter.in.web.AuthController;
import dev.platform.identity.adapter.in.web.EntitlementController;
import dev.platform.identity.adapter.in.web.FacebookAuthController;
import dev.platform.identity.adapter.in.web.GoogleAuthController;
import dev.platform.identity.adapter.in.web.IdentityExceptionHandler;
import dev.platform.identity.adapter.in.web.IdentityLinkController;
import dev.platform.identity.adapter.in.web.InternalCreditController;
import dev.platform.identity.adapter.in.web.MeController;
import dev.platform.identity.adapter.in.web.PageViewController;
import dev.platform.identity.adapter.in.web.PasswordAuthController;
import dev.platform.identity.adapter.in.web.ProfileController;
import dev.platform.identity.adapter.in.web.RelativeController;
import dev.platform.identity.adapter.in.web.ShareController;
import dev.platform.identity.application.AccountRecoveryUseCase;
import dev.platform.identity.application.AccountRepositoryPort;
import dev.platform.identity.application.AdminStatsUseCase;
import dev.platform.identity.application.AstroProfileUseCase;
import dev.platform.identity.application.AuthorizationStart;
import dev.platform.identity.application.ConsumeResult;
import dev.platform.identity.application.ConsumptionNotFoundException;
import dev.platform.identity.application.CreditConflictException;
import dev.platform.identity.application.EmailVerification;
import dev.platform.identity.application.EntitlementUseCase;
import dev.platform.identity.application.EntitlementView;
import dev.platform.identity.application.ForbiddenException;
import dev.platform.identity.application.GuestUseCase;
import dev.platform.identity.application.HumanCheckFailedException;
import dev.platform.identity.application.InvalidCreditTopicException;
import dev.platform.identity.application.InvalidRedirectUriException;
import dev.platform.identity.application.IssuedSession;
import dev.platform.identity.application.LedgerEntryView;
import dev.platform.identity.application.LoginMethodConflictException;
import dev.platform.identity.application.LoginMethodsView;
import dev.platform.identity.application.LoginResult;
import dev.platform.identity.application.MagicLinkUseCase;
import dev.platform.identity.application.NoProfileException;
import dev.platform.identity.application.OidcLoginUseCase;
import dev.platform.identity.application.OidcUnavailableException;
import dev.platform.identity.application.PageViewUseCase;
import dev.platform.identity.application.PasswordAuthUseCase;
import dev.platform.identity.application.ProfileNotFoundException;
import dev.platform.identity.application.ProfileUseCase;
import dev.platform.identity.application.ProfileView;
import dev.platform.identity.application.RelativeUseCase;
import dev.platform.identity.application.RelativeView;
import dev.platform.identity.application.RelativesFullException;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.application.ShareLink;
import dev.platform.identity.application.ShareUseCase;
import dev.platform.identity.application.SharedProfile;
import dev.platform.identity.application.ThrottledException;
import dev.platform.identity.application.UnauthenticatedException;
import dev.platform.identity.domain.BirthData;
import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.ChartProfile;
import dev.platform.identity.domain.CredentialValidationException;
import dev.platform.identity.domain.CreditSource;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.PassKind;
import dev.platform.identity.domain.ProfileLockedException;
import dev.platform.identity.domain.ProfileValidationException;
import dev.platform.identity.domain.RecoveryCode;
import dev.platform.identity.domain.Relation;
import dev.platform.identity.domain.RelativeLockedException;
import dev.platform.identity.domain.SessionToken;
import dev.platform.identity.domain.ShareId;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import dev.platform.starter.stats.DailyCounts;
import dev.platform.starter.web.PlatformWebAutoConfiguration;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest({
  AuthController.class,
  MeController.class,
  GoogleAuthController.class,
  ProfileController.class,
  AstroProfileController.class,
  ShareController.class,
  EntitlementController.class,
  InternalCreditController.class,
  PasswordAuthController.class,
  AccountSecurityController.class,
  FacebookAuthController.class,
  IdentityLinkController.class,
  AdminStatsController.class,
  PageViewController.class,
  RelativeController.class
})
@Import({PlatformWebAutoConfiguration.class, IdentityExceptionHandler.class})
class ContractTest {

  static final Instant EXPIRES = Instant.parse("2026-12-25T00:00:00Z");

  @Autowired MockMvc mvc;
  @Autowired RequestMappingHandlerMapping mappings;
  @MockitoBean GuestUseCase guests;
  @MockitoBean MagicLinkUseCase magicLinks;
  @MockitoBean SessionUseCase sessions;

  @MockitoBean(name = "googleLogin")
  OidcLoginUseCase oidc;

  @MockitoBean ProfileUseCase profiles;
  @MockitoBean AstroProfileUseCase astroProfiles;
  @MockitoBean ShareUseCase shares;
  @MockitoBean EntitlementUseCase entitlements;

  @MockitoBean(name = "facebookLogin")
  OidcLoginUseCase facebook;

  @MockitoBean PasswordAuthUseCase passwords;
  @MockitoBean AccountRecoveryUseCase recovery;
  @MockitoBean AdminStatsUseCase adminStats;
  @MockitoBean PageViewUseCase pageViews;
  @MockitoBean RelativeUseCase relatives;

  private static IssuedSession issued(Subject subject) {
    return new IssuedSession(SessionToken.generate(new SecureRandom()), subject, EXPIRES);
  }

  @Test
  void every_path_and_method_in_the_spec_is_served() {
    Set<String> served = new HashSet<>();
    for (Map.Entry<RequestMappingInfo, ?> e : mappings.getHandlerMethods().entrySet()) {
      for (RequestMethod m : e.getKey().getMethodsCondition().getMethods()) {
        e.getKey().getPatternValues().forEach(p -> served.add(m + " " + p));
      }
    }
    Set<String> declared = new HashSet<>();
    JsonNode paths = ContractSupport.openApi().get("paths");
    for (String path : paths.propertyNames()) {
      if (path.startsWith("/health/")) {
        continue; // actuator group, not a controller mapping
      }
      for (String method : paths.get(path).propertyNames()) {
        if (method.equals("parameters")) {
          continue; // Parameters shared by the operations are path metadata.
        }
        declared.add(method.toUpperCase(Locale.ROOT) + " " + path);
      }
    }

    assertThat(declared)
        .containsExactlyInAnyOrder(
            "POST /guests",
            "POST /auth/magic-links",
            "POST /auth/magic-links/verify",
            "GET /auth/google/authorization",
            "POST /auth/google/callback",
            "GET /me",
            "GET /me/profile",
            "PUT /me/profile",
            "DELETE /me/profile",
            "GET /me/astro-profile",
            "PUT /me/astro-profile",
            "DELETE /me/astro-profile",
            "GET /me/relatives",
            "POST /me/relatives",
            "GET /me/relatives/{id}",
            "PUT /me/relatives/{id}",
            "DELETE /me/relatives/{id}",
            "PUT /me/profile/share",
            "GET /me/profile/share",
            "DELETE /me/profile/share",
            "GET /shares/{share_id}",
            "GET /me/entitlements",
            "GET /me/ledger",
            "POST /internal/credits/consume",
            "POST /internal/credits/refund",
            "POST /internal/credits/reversals",
            "DELETE /sessions/current",
            "GET /auth/facebook/authorization",
            "POST /auth/facebook/callback",
            "POST /auth/password/signup",
            "POST /auth/password/login",
            "POST /auth/password/recover",
            "POST /auth/password/reset-requests",
            "POST /auth/password/resets",
            "POST /auth/email-verifications/verify",
            "GET /me/login-methods",
            "POST /me/password",
            "POST /me/credential",
            "POST /me/recovery-code",
            "PUT /me/email",
            "POST /me/identities/{provider}/authorization",
            "POST /me/identities/{provider}/callback",
            "DELETE /me/identities/{provider}",
            "PUT /me/display-name",
            "POST /internal/page-views",
            "GET /admin/stats",
            "GET /admin/accounts",
            "GET /admin/accounts/{id}",
            "GET /admin/traffic");
    assertThat(served).containsAll(declared);
  }

  @Test
  void guest_response_matches_the_spec() throws Exception {
    when(guests.create(Site.TUVI)).thenReturn(issued(new Subject.Guest(UUID.randomUUID())));

    JsonNode json = body(mvc.perform(post("/guests")), 201);

    assertThat(ContractSupport.componentSchema("GuestSession").validate(json)).isEmpty();
  }

  @Test
  void magic_link_accepted_matches_the_spec() throws Exception {
    JsonNode json = body(mvc.perform(json("/auth/magic-links", "{\"email\":\"a@b.co\"}")), 202);

    assertThat(ContractSupport.componentSchema("MagicLinkAccepted").validate(json)).isEmpty();
  }

  @Test
  void login_response_matches_the_spec() throws Exception {
    when(magicLinks.verify(eq(Site.TUVI), eq("tok"), any()))
        .thenReturn(new LoginResult(issued(new Subject.Account(UUID.randomUUID())), false));

    JsonNode json = body(mvc.perform(json("/auth/magic-links/verify", "{\"token\":\"tok\"}")), 200);

    assertThat(ContractSupport.componentSchema("LoginSession").validate(json)).isEmpty();
  }

  @Test
  void google_responses_match_the_spec() throws Exception {
    URI redirect = URI.create("http://localhost:3001/vi/dang-nhap/google");
    when(oidc.start(eq(Site.TUVI), eq(redirect), any()))
        .thenReturn(
            new AuthorizationStart(
                URI.create("https://accounts.google.com/o/oauth2/v2/auth?x=1"),
                SessionToken.generate(new SecureRandom()).value()));
    when(oidc.callback(eq("c"), eq("s"), any()))
        .thenReturn(new LoginResult(issued(new Subject.Account(UUID.randomUUID())), true));

    JsonNode authorization =
        body(
            mvc.perform(
                get("/auth/google/authorization").param("redirect_uri", redirect.toString())),
            200);
    JsonNode login =
        body(mvc.perform(json("/auth/google/callback", "{\"code\":\"c\",\"state\":\"s\"}")), 200);

    assertThat(ContractSupport.componentSchema("GoogleAuthorization").validate(authorization))
        .isEmpty();
    assertThat(ContractSupport.componentSchema("LoginSession").validate(login)).isEmpty();
  }

  @Test
  void google_problems_match_the_spec() throws Exception {
    org.mockito.Mockito.doThrow(new InvalidRedirectUriException())
        .when(oidc)
        .start(eq(Site.TUVI), any(), any());
    JsonNode badRedirect =
        body(
            mvc.perform(get("/auth/google/authorization").param("redirect_uri", "https://x.y/")),
            400);
    when(oidc.callback(any(), any(), any())).thenThrow(new UnauthenticatedException());
    JsonNode rejected =
        body(mvc.perform(json("/auth/google/callback", "{\"code\":\"c\",\"state\":\"s\"}")), 401);
    org.mockito.Mockito.doThrow(OidcUnavailableException.notConfigured())
        .when(oidc)
        .start(eq(Site.TUVI), any(), any());
    JsonNode disabled =
        body(
            mvc.perform(get("/auth/google/authorization").param("redirect_uri", "https://x.y/")),
            503);

    for (JsonNode problem : new JsonNode[] {badRedirect, rejected, disabled}) {
      assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    }
    assertThat(badRedirect.get("errors").get(0).get("field").asString()).isEqualTo("redirect_uri");
    assertThat(disabled.get("detail").asString()).isEqualTo("Google login is not configured");
  }

  @Test
  void me_responses_match_the_spec() throws Exception {
    UUID account = UUID.randomUUID();
    when(sessions.resolve("g", Site.TUVI)).thenReturn(new Subject.Guest(UUID.randomUUID()));
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(account));
    when(sessions.accountEmail(account)).thenReturn(Optional.of(new Email("tuan@example.com")));

    JsonNode guest = body(mvc.perform(get("/me").header("Authorization", "Bearer g")), 200);
    JsonNode acct = body(mvc.perform(get("/me").header("Authorization", "Bearer a")), 200);

    assertThat(ContractSupport.componentSchema("Me").validate(guest)).isEmpty();
    assertThat(ContractSupport.componentSchema("Me").validate(acct)).isEmpty();
  }

  @Test
  void display_name_is_on_me_and_editable_by_the_account_only() throws Exception {
    UUID account = UUID.randomUUID();
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(account));
    when(sessions.resolve("g", Site.TUVI)).thenReturn(new Subject.Guest(UUID.randomUUID()));
    when(sessions.accountDisplayName(account)).thenReturn(Optional.of("Nguyễn An"));
    when(sessions.accountUsername(account)).thenReturn(Optional.of("nguyen.an"));

    JsonNode me = body(mvc.perform(get("/me").header("Authorization", "Bearer a")), 200);
    var put =
        mvc.perform(
                put("/me/display-name")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"display_name\":\"Trần B\"}")
                    .header("Authorization", "Bearer a"))
            .andReturn()
            .getResponse();
    JsonNode guest =
        body(
            mvc.perform(
                put("/me/display-name")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"display_name\":\"x\"}")
                    .header("Authorization", "Bearer g")),
            403);

    assertThat(ContractSupport.componentSchema("Me").validate(me)).isEmpty();
    assertThat(me.get("display_name").asString()).isEqualTo("Nguyễn An");
    assertThat(me.get("username").asString()).isEqualTo("nguyen.an");
    assertThat(put.getStatus()).isEqualTo(204);
    org.mockito.Mockito.verify(sessions).updateDisplayName(account, "Trần B");
    assertThat(ContractSupport.componentSchema("Problem").validate(guest)).isEmpty();
  }

  @Test
  void logout_is_204() throws Exception {
    when(sessions.resolve("t", Site.TUVI)).thenReturn(new Subject.Guest(UUID.randomUUID()));

    assertThat(
            mvc.perform(delete("/sessions/current").header("Authorization", "Bearer t"))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(204);
  }

  @Test
  void problems_match_the_spec() throws Exception {
    JsonNode unauthenticated = body(mvc.perform(get("/me")), 401);
    JsonNode invalid = body(mvc.perform(json("/auth/magic-links", "{\"email\":\"x\"}")), 400);
    when(magicLinks.verify(eq(Site.TUVI), eq("bad"), any()))
        .thenThrow(new UnauthenticatedException());
    JsonNode badToken =
        body(mvc.perform(json("/auth/magic-links/verify", "{\"token\":\"bad\"}")), 401);

    for (JsonNode problem : new JsonNode[] {unauthenticated, invalid, badToken}) {
      assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    }
    assertThat(unauthenticated.get("type").asString()).isEqualTo("urn:problem:unauthenticated");
  }

  private static final String PUT_BODY =
      "{\"label\":\"Me\",\"birth\":{\"birth\":\"1994-03-12T05:30\",\"gender\":\"female\"},"
          + "\"calendar\":\"VN\"}";

  private static ProfileView profileView(boolean locked) {
    return new ProfileView(
        ChartProfile.create(
            UUID.randomUUID(),
            "Me",
            new BirthData("1994-03-12T05:30", null, "female"),
            Calendar.VN),
        locked);
  }

  @Test
  void profile_responses_match_the_spec() throws Exception {
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(UUID.randomUUID()));
    when(profiles.get(any())).thenReturn(Optional.of(profileView(true)));
    when(profiles.put(any(), eq("Me"), any(), eq(Calendar.VN))).thenReturn(profileView(false));

    JsonNode got = body(mvc.perform(get("/me/profile").header("Authorization", "Bearer a")), 200);
    JsonNode put =
        body(
            mvc.perform(
                put("/me/profile")
                    .header("Authorization", "Bearer a")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PUT_BODY)),
            200);

    assertThat(ContractSupport.componentSchema("Profile").validate(got)).isEmpty();
    assertThat(ContractSupport.componentSchema("Profile").validate(put)).isEmpty();
    assertThat(got.get("birth").get("zone").asString()).isEqualTo("Asia/Ho_Chi_Minh");
    assertThat(
            ContractSupport.componentSchema("ProfileRequest")
                .validate(JsonMapper.shared().readTree(PUT_BODY)))
        .isEmpty();
  }

  @Test
  void profile_problems_match_the_spec_and_never_echo_birth_data() throws Exception {
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(UUID.randomUUID()));
    when(profiles.get(any())).thenReturn(Optional.empty());
    JsonNode missing =
        body(mvc.perform(get("/me/profile").header("Authorization", "Bearer a")), 404);
    when(profiles.put(any(), any(), any(), any())).thenThrow(new ProfileLockedException());
    JsonNode locked =
        body(
            mvc.perform(
                put("/me/profile")
                    .header("Authorization", "Bearer a")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PUT_BODY)),
            409);
    JsonNode invalid =
        body(
            mvc.perform(
                put("/me/profile")
                    .header("Authorization", "Bearer a")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PUT_BODY.replace("1994-03-12T05:30", "1994-02-30T05:30"))),
            400);
    JsonNode noAuth = body(mvc.perform(get("/me/profile")), 401);

    for (JsonNode problem : new JsonNode[] {missing, locked, invalid, noAuth}) {
      assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    }
    assertThat(locked.get("reason").asString()).isEqualTo("profile_locked");
    assertThat(locked.get("type").asString()).isEqualTo("urn:problem:conflict");
    assertThat(invalid.get("errors").get(0).get("field").asString()).isEqualTo("birth.birth");
    assertThat(invalid.toString()).doesNotContain("1994");
  }

  private static final String RELATIVE_BODY =
      "{\"relation\":\"con_trai\",\"label\":\"Minh\",\"birth\":{\"birth\":\"2015-06-01T08:00\","
          + "\"gender\":\"male\"},\"calendar\":\"VN\"}";

  private static RelativeView relativeView(boolean locked) {
    return new RelativeView(
        UUID.randomUUID(),
        Relation.CON_TRAI,
        "Minh",
        new BirthData("2015-06-01T08:00", null, "male"),
        Calendar.VN,
        locked);
  }

  private static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request) {
    return request.header("Authorization", "Bearer a");
  }

  private static MockHttpServletRequestBuilder withBody(MockHttpServletRequestBuilder request) {
    return bearer(request).contentType(MediaType.APPLICATION_JSON).content(RELATIVE_BODY);
  }

  @Test
  void relative_responses_match_the_spec() throws Exception {
    UUID account = UUID.randomUUID();
    UUID id = UUID.randomUUID();
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(account));
    when(relatives.list(account)).thenReturn(List.of(relativeView(true)));
    when(relatives.create(eq(account), any())).thenReturn(relativeView(false));
    when(relatives.get(account, id)).thenReturn(relativeView(false));
    when(relatives.update(eq(account), eq(id), any())).thenReturn(relativeView(true));

    JsonNode list = body(mvc.perform(bearer(get("/me/relatives"))), 200);
    JsonNode created = body(mvc.perform(withBody(post("/me/relatives"))), 201);
    JsonNode got = body(mvc.perform(bearer(get("/me/relatives/" + id))), 200);
    JsonNode updated = body(mvc.perform(withBody(put("/me/relatives/" + id))), 200);
    int deleted =
        mvc.perform(bearer(delete("/me/relatives/" + id))).andReturn().getResponse().getStatus();

    assertThat(list).hasSize(1);
    for (JsonNode relative : new JsonNode[] {list.get(0), created, got, updated}) {
      assertThat(ContractSupport.componentSchema("Relative").validate(relative)).isEmpty();
    }
    assertThat(created.get("relation").asString()).isEqualTo("con_trai");
    assertThat(got.get("birth").get("zone").asString()).isEqualTo("Asia/Ho_Chi_Minh");
    assertThat(deleted).isEqualTo(204);
    assertThat(
            ContractSupport.componentSchema("RelativeRequest")
                .validate(JsonMapper.shared().readTree(RELATIVE_BODY)))
        .isEmpty();
  }

  @Test
  void relative_problems_match_the_spec_and_never_echo_birth_data() throws Exception {
    UUID account = UUID.randomUUID();
    UUID id = UUID.randomUUID();
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(account));
    when(sessions.resolve("g", Site.TUVI)).thenReturn(new Subject.Guest(UUID.randomUUID()));
    when(relatives.create(eq(account), any())).thenThrow(new RelativesFullException());
    when(relatives.get(account, id)).thenThrow(new ProfileNotFoundException());
    doThrow(new RelativeLockedException()).when(relatives).delete(account, id);
    when(relatives.update(eq(account), eq(id), any()))
        .thenThrow(new ProfileValidationException("relation", "relation_gender_mismatch"));

    JsonNode full = body(mvc.perform(withBody(post("/me/relatives"))), 409);
    JsonNode missing = body(mvc.perform(bearer(get("/me/relatives/" + id))), 404);
    JsonNode locked = body(mvc.perform(bearer(delete("/me/relatives/" + id))), 409);
    JsonNode mismatch = body(mvc.perform(withBody(put("/me/relatives/" + id))), 400);
    JsonNode unknownRelation =
        body(
            mvc.perform(
                bearer(post("/me/relatives"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(RELATIVE_BODY.replace("con_trai", "hang_xom"))),
            400);
    JsonNode guest =
        body(mvc.perform(get("/me/relatives").header("Authorization", "Bearer g")), 404);
    JsonNode astro = body(mvc.perform(bearer(get("/me/relatives")).header("X-Site", "astro")), 404);
    JsonNode noAuth = body(mvc.perform(get("/me/relatives")), 401);

    for (JsonNode problem :
        new JsonNode[] {full, missing, locked, mismatch, unknownRelation, guest, astro, noAuth}) {
      assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
      assertThat(problem.toString()).doesNotContain("2015");
    }
    assertThat(full.get("reason").asString()).isEqualTo("relatives_full");
    assertThat(full.get("type").asString()).isEqualTo("urn:problem:conflict");
    assertThat(locked.get("reason").asString()).isEqualTo("relative_locked");
    assertThat(missing.get("reason").asString()).isEqualTo("not_found");
    assertThat(guest.get("reason").asString()).isEqualTo("not_found");
    assertThat(astro.get("reason").asString()).isEqualTo("not_found");
    assertThat(mismatch.get("errors").get(0).get("field").asString()).isEqualTo("relation");
    assertThat(mismatch.get("errors").get(0).get("message").asString())
        .isEqualTo("relation_gender_mismatch");
    assertThat(unknownRelation.get("errors").get(0).get("field").asString()).isEqualTo("relation");
    verify(relatives, never()).list(any());
  }

  @Test
  void delete_profile_is_204() throws Exception {
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(UUID.randomUUID()));

    assertThat(
            mvc.perform(delete("/me/profile").header("Authorization", "Bearer a"))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(204);
  }

  @Test
  void share_responses_match_the_spec() throws Exception {
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(UUID.randomUUID()));
    ShareLink link = new ShareLink(ShareId.random(new SecureRandom()), EXPIRES);
    when(shares.create(any())).thenReturn(link);
    when(shares.get(any())).thenReturn(Optional.of(link));
    when(shares.resolve(link.id().value()))
        .thenReturn(
            Optional.of(
                new SharedProfile(new BirthData("1994-03-12T05:30", null, "female"), Calendar.VN)));

    JsonNode put =
        body(mvc.perform(put("/me/profile/share").header("Authorization", "Bearer a")), 200);
    JsonNode got =
        body(mvc.perform(get("/me/profile/share").header("Authorization", "Bearer a")), 200);
    JsonNode shared = body(mvc.perform(get("/shares/" + link.id().value())), 200);

    assertThat(ContractSupport.componentSchema("ShareLink").validate(put)).isEmpty();
    assertThat(ContractSupport.componentSchema("ShareLink").validate(got)).isEmpty();
    assertThat(ContractSupport.componentSchema("SharedProfile").validate(shared)).isEmpty();
    assertThat(
            mvc.perform(delete("/me/profile/share").header("Authorization", "Bearer a"))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(204);
  }

  @Test
  void share_problems_match_the_spec() throws Exception {
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(UUID.randomUUID()));
    when(shares.create(any())).thenThrow(new NoProfileException());
    when(shares.get(any())).thenReturn(Optional.empty());
    when(shares.resolve(any())).thenReturn(Optional.empty());

    JsonNode noProfile =
        body(mvc.perform(put("/me/profile/share").header("Authorization", "Bearer a")), 409);
    JsonNode none =
        body(mvc.perform(get("/me/profile/share").header("Authorization", "Bearer a")), 404);
    JsonNode unknown = body(mvc.perform(get("/shares/bad")), 404);
    JsonNode noAuth = body(mvc.perform(put("/me/profile/share")), 401);

    for (JsonNode problem : new JsonNode[] {noProfile, none, unknown, noAuth}) {
      assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    }
    assertThat(noProfile.get("reason").asString()).isEqualTo("no_profile");
  }

  private static final UUID READING = UUID.randomUUID();
  private static final String CONSUME_BODY =
      "{\"account_id\":\""
          + UUID.randomUUID()
          + "\",\"reading_id\":\""
          + READING
          + "\",\"topic\":\"TaiLoc\"}";

  private static String reversalBody(int credits) {
    return "{\"account_id\":\""
        + UUID.randomUUID()
        + "\",\"order_id\":\""
        + UUID.randomUUID()
        + "\",\"credits\":"
        + credits
        + "}";
  }

  @Test
  void entitlements_and_ledger_match_the_spec() throws Exception {
    when(sessions.resolve("a", Site.TUVI)).thenReturn(new Subject.Account(UUID.randomUUID()));
    when(entitlements.view(any()))
        .thenReturn(
            new EntitlementView(
                2,
                new EntitlementView.PassView(PassKind.MONTH, EXPIRES, 1),
                java.util.List.of("daily_detail")),
            new EntitlementView(0, null, java.util.List.of()),
            new EntitlementView(
                0,
                new EntitlementView.PassView(PassKind.YEAR, EXPIRES, null),
                java.util.List.of("daily_detail", "yearly_reading")),
            new EntitlementView(1, null, java.util.List.of(), true));
    when(entitlements.ledger(any()))
        .thenReturn(
            java.util.List.of(
                new LedgerEntryView(-1, CreditSource.CREDIT, "consume", "TaiLoc", EXPIRES),
                new LedgerEntryView(1, CreditSource.CREDIT, "signup_bonus", null, EXPIRES)));

    for (int i = 0; i < 4; i++) {
      JsonNode view =
          body(mvc.perform(get("/me/entitlements").header("Authorization", "Bearer a")), 200);
      assertThat(ContractSupport.componentSchema("Entitlements").validate(view)).isEmpty();
      if (i == 0) {
        assertThat(view.get("pass").get("questions_left").asInt()).isEqualTo(1);
      }
      assertThat(view.get("admin").asBoolean()).isEqualTo(i == 3);
    }
    JsonNode ledger = body(mvc.perform(get("/me/ledger").header("Authorization", "Bearer a")), 200);
    assertThat(ledger).hasSize(2);
    for (JsonNode entry : ledger) {
      assertThat(ContractSupport.componentSchema("LedgerEntry").validate(entry)).isEmpty();
    }
  }

  @Test
  void a_guest_gets_403_on_entitlements() throws Exception {
    when(sessions.resolve("g", Site.TUVI)).thenReturn(new Subject.Guest(UUID.randomUUID()));
    when(entitlements.view(any())).thenThrow(new ForbiddenException());

    JsonNode problem =
        body(mvc.perform(get("/me/entitlements").header("Authorization", "Bearer g")), 403);

    assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    assertThat(problem.get("type").asString()).isEqualTo("urn:problem:forbidden");
    assertThat(body(mvc.perform(get("/me/entitlements")), 401).get("status").asInt())
        .isEqualTo(401);
  }

  @Test
  void internal_credit_operations_match_the_spec() throws Exception {
    when(entitlements.consume(any(), eq(READING), eq("TaiLoc"), any(), any()))
        .thenReturn(
            new ConsumeResult(CreditSource.CREDIT, 3), new ConsumeResult(CreditSource.ADMIN, 3));

    JsonNode consumed = body(mvc.perform(json("/internal/credits/consume", CONSUME_BODY)), 200);
    JsonNode refunded =
        body(
            mvc.perform(json("/internal/credits/refund", "{\"reading_id\":\"" + READING + "\"}")),
            200);
    JsonNode reversed =
        body(mvc.perform(json("/internal/credits/reversals", reversalBody(5))), 200);

    assertThat(ContractSupport.componentSchema("ConsumeResult").validate(consumed)).isEmpty();
    assertThat(ContractSupport.componentSchema("RefundResult").validate(refunded)).isEmpty();
    assertThat(ContractSupport.componentSchema("ReversalResult").validate(reversed)).isEmpty();
    assertThat(consumed.get("credits_left").asInt()).isEqualTo(3);
    JsonNode admin = body(mvc.perform(json("/internal/credits/consume", CONSUME_BODY)), 200);
    assertThat(ContractSupport.componentSchema("ConsumeResult").validate(admin)).isEmpty();
    assertThat(admin.get("source").asString()).isEqualTo("ADMIN");
    assertThat(
            ContractSupport.componentSchema("ConsumeRequest")
                .validate(JsonMapper.shared().readTree(CONSUME_BODY)))
        .isEmpty();
    assertThat(
            ContractSupport.componentSchema("ConsumeRequest")
                .validate(JsonMapper.shared().readTree("{}")))
        .isNotEmpty();
  }

  @Test
  void internal_credit_problems_match_the_spec() throws Exception {
    when(entitlements.consume(any(), any(), any(), any(), any()))
        .thenThrow(new CreditConflictException("no_credits"));
    org.mockito.Mockito.doThrow(new CreditConflictException("family_pass_required"))
        .when(entitlements)
        .consume(any(), any(), eq("SucKhoe"), any(), any());
    org.mockito.Mockito.doThrow(new InvalidCreditTopicException())
        .when(entitlements)
        .consume(any(), any(), eq("Nope"), any(), any());
    org.mockito.Mockito.doThrow(new ConsumptionNotFoundException())
        .when(entitlements)
        .refund(any(), any());
    org.mockito.Mockito.doThrow(new CreditConflictException("insufficient_credits"))
        .when(entitlements)
        .reverse(any(), any(), org.mockito.ArgumentMatchers.anyInt());

    JsonNode conflict = body(mvc.perform(json("/internal/credits/consume", CONSUME_BODY)), 409);
    JsonNode missing =
        body(
            mvc.perform(
                json("/internal/credits/refund", "{\"reading_id\":\"" + UUID.randomUUID() + "\"}")),
            404);
    JsonNode spent = body(mvc.perform(json("/internal/credits/reversals", reversalBody(5))), 409);
    JsonNode invalid =
        body(
            mvc.perform(json("/internal/credits/consume", CONSUME_BODY.replace("TaiLoc", "Nope"))),
            400);
    JsonNode zero = body(mvc.perform(json("/internal/credits/reversals", reversalBody(0))), 400);
    String relativeBody =
        CONSUME_BODY
            .replace("TaiLoc", "SucKhoe")
            .replace("}", ",\"relative_id\":\"" + UUID.randomUUID() + "\"}");
    JsonNode family = body(mvc.perform(json("/internal/credits/consume", relativeBody)), 409);
    assertThat(
            ContractSupport.componentSchema("ConsumeRequest")
                .validate(JsonMapper.shared().readTree(relativeBody)))
        .isEmpty();

    for (JsonNode problem : new JsonNode[] {conflict, missing, spent, invalid, zero, family}) {
      assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    }
    assertThat(conflict.get("reason").asString()).isEqualTo("no_credits");
    assertThat(conflict.get("type").asString()).isEqualTo("urn:problem:conflict");
    assertThat(spent.get("reason").asString()).isEqualTo("insufficient_credits");
    assertThat(family.get("reason").asString()).isEqualTo("family_pass_required");
    assertThat(family.get("type").asString()).isEqualTo("urn:problem:conflict");
  }

  @Test
  void password_responses_match_the_spec() throws Exception {
    LoginResult login = new LoginResult(issued(new Subject.Account(UUID.randomUUID())), true);
    RecoveryCode code = RecoveryCode.generate(new SecureRandom());
    when(passwords.signup(any()))
        .thenReturn(new PasswordAuthUseCase.Signup(login, code, EmailVerification.NOT_SENT));
    when(passwords.login(any())).thenReturn(login);
    when(recovery.recover(any())).thenReturn(new AccountRecoveryUseCase.Recovered(login, code));
    when(recovery.resetPassword(eq(Site.TUVI), any(), any(), any())).thenReturn(login);

    JsonNode signup =
        body(
            mvc.perform(
                json("/auth/password/signup", "{\"username\":\"tuan\",\"password\":\"x\"}")),
            201);
    JsonNode logged =
        body(
            mvc.perform(json("/auth/password/login", "{\"username\":\"tuan\",\"password\":\"x\"}")),
            200);
    JsonNode recovered =
        body(
            mvc.perform(
                json(
                    "/auth/password/recover",
                    "{\"username\":\"tuan\",\"recovery_code\":\"c\",\"new_password\":\"x\"}")),
            200);
    JsonNode accepted =
        body(mvc.perform(json("/auth/password/reset-requests", "{\"login\":\"tuan\"}")), 202);
    JsonNode reset =
        body(
            mvc.perform(json("/auth/password/resets", "{\"token\":\"t\",\"new_password\":\"x\"}")),
            200);
    var verified =
        mvc.perform(json("/auth/email-verifications/verify", "{\"token\":\"t\"}"))
            .andReturn()
            .getResponse();

    assertThat(ContractSupport.componentSchema("PasswordSignup").validate(signup)).isEmpty();
    assertThat(signup.get("email_verification").asString()).isEqualTo("not_sent");
    assertThat(ContractSupport.componentSchema("LoginSession").validate(logged)).isEmpty();
    assertThat(ContractSupport.componentSchema("PasswordRecovered").validate(recovered)).isEmpty();
    assertThat(ContractSupport.componentSchema("MagicLinkAccepted").validate(accepted)).isEmpty();
    assertThat(ContractSupport.componentSchema("LoginSession").validate(reset)).isEmpty();
    assertThat(verified.getStatus()).isEqualTo(204);
  }

  @Test
  void password_problems_match_the_spec() throws Exception {
    when(passwords.login(any()))
        .thenThrow(new ThrottledException(java.time.Duration.ofMillis(1500)));
    when(passwords.signup(any()))
        .thenThrow(
            new LoginMethodConflictException(LoginMethodConflictException.Reason.USERNAME_TAKEN));
    when(recovery.recover(any())).thenThrow(new HumanCheckFailedException());
    org.mockito.Mockito.doThrow(new CredentialValidationException("new_password", "too short"))
        .when(recovery)
        .resetPassword(eq(Site.TUVI), any(), any(), any());

    var throttledResponse =
        mvc.perform(json("/auth/password/login", "{\"username\":\"tuan\",\"password\":\"x\"}"))
            .andReturn()
            .getResponse();
    JsonNode throttled = JsonMapper.shared().readTree(throttledResponse.getContentAsString());
    JsonNode taken =
        body(
            mvc.perform(
                json("/auth/password/signup", "{\"username\":\"tuan\",\"password\":\"x\"}")),
            409);
    JsonNode bot =
        body(
            mvc.perform(
                json(
                    "/auth/password/recover",
                    "{\"username\":\"tuan\",\"recovery_code\":\"c\",\"new_password\":\"x\"}")),
            400);
    JsonNode weak =
        body(
            mvc.perform(json("/auth/password/resets", "{\"token\":\"t\",\"new_password\":\"x\"}")),
            400);

    assertThat(throttledResponse.getStatus()).isEqualTo(429);
    assertThat(throttledResponse.getHeader("Retry-After")).isEqualTo("2");
    assertThat(throttled.get("reason").asString()).isEqualTo("login_throttled");
    assertThat(throttled.get("retry_after_s").asLong()).isEqualTo(2L);
    assertThat(taken.get("reason").asString()).isEqualTo("username_taken");
    assertThat(bot.get("reason").asString()).isEqualTo("challenge_failed");
    assertThat(weak.get("errors").get(0).get("field").asString()).isEqualTo("new_password");
    for (JsonNode problem : new JsonNode[] {throttled, taken, bot, weak}) {
      assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    }
  }

  @Test
  void login_methods_and_account_security_match_the_spec() throws Exception {
    String token = SessionToken.generate(new SecureRandom()).value();
    UUID account = UUID.randomUUID();
    when(sessions.resolve(token, Site.TUVI)).thenReturn(new Subject.Account(account));
    when(passwords.loginMethods(account))
        .thenReturn(
            new LoginMethodsView(
                "tuan",
                true,
                null,
                "t***@e***.com",
                java.util.List.of(
                    new AccountRepositoryPort.LinkedIdentity(LoginProvider.GOOGLE, EXPIRES)),
                true));
    RecoveryCode code = RecoveryCode.generate(new SecureRandom());
    when(passwords.regenerateRecoveryCode(eq(account), any())).thenReturn(code);
    when(passwords.addCredential(eq(account), any(), any())).thenReturn(code);
    when(recovery.changeEmail(eq(Site.TUVI), eq(account), any(), any(), any()))
        .thenReturn(EmailVerification.SENT);

    JsonNode methods =
        body(mvc.perform(get("/me/login-methods").header("Authorization", "Bearer " + token)), 200);
    JsonNode regenerated =
        body(
            mvc.perform(
                json("/me/recovery-code", "{\"current_password\":\"x\"}")
                    .header("Authorization", "Bearer " + token)),
            200);
    JsonNode added =
        body(
            mvc.perform(
                json("/me/credential", "{\"username\":\"tuan\",\"password\":\"x\"}")
                    .header("Authorization", "Bearer " + token)),
            201);
    JsonNode email =
        body(
            mvc.perform(
                put("/me/email")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"a@b.co\"}")
                    .header("Authorization", "Bearer " + token)),
            202);
    var changed =
        mvc.perform(
                json("/me/password", "{\"current_password\":\"x\",\"new_password\":\"y\"}")
                    .header("Authorization", "Bearer " + token))
            .andReturn()
            .getResponse();

    assertThat(ContractSupport.componentSchema("LoginMethods").validate(methods)).isEmpty();
    assertThat(methods.has("email_masked")).isFalse();
    assertThat(ContractSupport.componentSchema("RecoveryCode").validate(regenerated)).isEmpty();
    assertThat(ContractSupport.componentSchema("RecoveryCode").validate(added)).isEmpty();
    assertThat(ContractSupport.componentSchema("EmailVerificationOutcome").validate(email))
        .isEmpty();
    assertThat(changed.getStatus()).isEqualTo(204);
  }

  @Test
  void account_security_needs_an_account_session() throws Exception {
    String guest = SessionToken.generate(new SecureRandom()).value();
    when(sessions.resolve(guest, Site.TUVI)).thenReturn(new Subject.Guest(UUID.randomUUID()));

    JsonNode forbidden =
        body(mvc.perform(get("/me/login-methods").header("Authorization", "Bearer " + guest)), 403);
    JsonNode missing = body(mvc.perform(get("/me/login-methods")), 401);

    assertThat(ContractSupport.componentSchema("Problem").validate(forbidden)).isEmpty();
    assertThat(ContractSupport.componentSchema("Problem").validate(missing)).isEmpty();
  }

  @Test
  void facebook_and_link_responses_match_the_spec() throws Exception {
    URI redirect = URI.create("http://localhost:3001/vi/dang-nhap/facebook");
    AuthorizationStart start =
        new AuthorizationStart(
            URI.create("https://www.facebook.com/v21.0/dialog/oauth?x=1"),
            SessionToken.generate(new SecureRandom()).value());
    when(facebook.start(eq(Site.TUVI), eq(redirect), any())).thenReturn(start);
    when(facebook.callback(eq("c"), eq("s"), any()))
        .thenReturn(new LoginResult(issued(new Subject.Account(UUID.randomUUID())), true));
    String token = SessionToken.generate(new SecureRandom()).value();
    UUID account = UUID.randomUUID();
    when(sessions.resolve(token, Site.TUVI)).thenReturn(new Subject.Account(account));
    when(oidc.startLink(Site.TUVI, redirect, account)).thenReturn(start);
    org.mockito.Mockito.doThrow(
            new LoginMethodConflictException(LoginMethodConflictException.Reason.LAST_LOGIN_METHOD))
        .when(facebook)
        .unlink(account);

    JsonNode authorization =
        body(
            mvc.perform(
                get("/auth/facebook/authorization").param("redirect_uri", redirect.toString())),
            200);
    JsonNode login =
        body(mvc.perform(json("/auth/facebook/callback", "{\"code\":\"c\",\"state\":\"s\"}")), 200);
    JsonNode link =
        body(
            mvc.perform(
                json(
                        "/me/identities/google/authorization",
                        "{\"redirect_uri\":\"" + redirect + "\"}")
                    .header("Authorization", "Bearer " + token)),
            200);
    var linked =
        mvc.perform(
                json("/me/identities/google/callback", "{\"code\":\"c\",\"state\":\"s\"}")
                    .header("Authorization", "Bearer " + token))
            .andReturn()
            .getResponse();
    JsonNode last =
        body(
            mvc.perform(
                delete("/me/identities/facebook").header("Authorization", "Bearer " + token)),
            409);
    JsonNode unknown =
        body(
            mvc.perform(delete("/me/identities/github").header("Authorization", "Bearer " + token)),
            404);

    assertThat(ContractSupport.componentSchema("GoogleAuthorization").validate(authorization))
        .isEmpty();
    assertThat(ContractSupport.componentSchema("LoginSession").validate(login)).isEmpty();
    assertThat(ContractSupport.componentSchema("GoogleAuthorization").validate(link)).isEmpty();
    assertThat(linked.getStatus()).isEqualTo(204);
    assertThat(last.get("reason").asString()).isEqualTo("last_login_method");
    assertThat(ContractSupport.componentSchema("Problem").validate(unknown)).isEmpty();
  }

  @Test
  void schema_checks_are_not_vacuous() {
    JsonNode bad = JsonMapper.shared().readTree("{\"kind\":\"robot\"}");
    assertThat(ContractSupport.componentSchema("Me").validate(bad)).isNotEmpty();
    assertThat(ContractSupport.componentSchema("GuestSession").validate(bad)).isNotEmpty();
    assertThat(ContractSupport.componentSchema("Problem").validate(bad)).isNotEmpty();
  }

  @Test
  void admin_stats_bodies_match_the_spec() throws Exception {
    LocalDate today = LocalDate.of(2026, 12, 11);
    DailyCounts counts = new DailyCounts(4, Map.of(today, 2L));
    var window = counts.window(today);
    var series = counts.series(today);
    UUID id = UUID.randomUUID();
    var summary =
        new AdminStatsUseCase.AccountSummary(
            id, "a@b.co", null, null, List.of("google", "password"), EXPIRES, null, 3);
    when(adminStats.stats(Site.TUVI))
        .thenReturn(
            new AdminStatsUseCase.Stats(
                window,
                window,
                window,
                Map.of("google", 1L, "facebook", 0L, "password", 1L, "email_only", 0L),
                new AdminStatsUseCase.Credits(window, window, window, 5, 1),
                window,
                window,
                2,
                new AdminStatsUseCase.Series(series, series, series)));
    when(adminStats.accounts(Site.ASTRO, "a", 1))
        .thenReturn(new AdminStatsUseCase.AccountPage(List.of(summary), 1, false));
    when(adminStats.account(Site.TUVI, id))
        .thenReturn(
            new AdminStatsUseCase.AccountDetail(
                summary,
                List.of(new LedgerEntryView(-1, CreditSource.CREDIT, "consume", "TaiLoc", EXPIRES)),
                List.of(new AdminStatsUseCase.PassRow("MONTH", EXPIRES, EXPIRES, null)),
                1,
                0));
    when(pageViews.traffic(Site.TUVI))
        .thenReturn(
            new PageViewUseCase.Traffic(
                window,
                counts.windowWithoutTotal(today),
                series,
                series,
                List.of(new PageViewUseCase.Ranked("/vi", 3)),
                List.of(new PageViewUseCase.Ranked("google", 3)),
                Map.of("mobile", 3L, "tablet", 0L, "desktop", 0L)));

    JsonNode stats = body(mvc.perform(get("/admin/stats")), 200);
    JsonNode list = body(mvc.perform(get("/admin/accounts?site=astro&q=a")), 200);
    JsonNode detail = body(mvc.perform(get("/admin/accounts/" + id)), 200);
    JsonNode traffic = body(mvc.perform(get("/admin/traffic?site=tuvi")), 200);

    assertThat(ContractSupport.componentSchema("AdminStats").validate(stats)).isEmpty();
    assertThat(ContractSupport.componentSchema("AdminAccountList").validate(list)).isEmpty();
    assertThat(ContractSupport.componentSchema("AdminAccountDetail").validate(detail)).isEmpty();
    assertThat(ContractSupport.componentSchema("AdminTraffic").validate(traffic)).isEmpty();
    assertThat(stats.get("series").get("accounts").get(29).get("day").asString())
        .isEqualTo("2026-12-11");
    assertThat(traffic.get("visitors").has("total")).isFalse();
    JsonNode bad = JsonMapper.shared().readTree("{\"views\":{\"today\":1},\"items\":[{}]}");
    for (String s : List.of("AdminStats", "AdminAccountList", "AdminTraffic")) {
      assertThat(ContractSupport.componentSchema(s).validate(bad)).as(s).isNotEmpty();
    }
    var badSite = mvc.perform(get("/admin/stats?site=x")).andReturn().getResponse();
    assertThat(badSite.getStatus()).isEqualTo(400);
    assertThat(badSite.getContentAsString()).contains("\"field\":\"site\"");
  }

  @Test
  void page_view_batch_is_204_and_the_example_matches_the_spec() throws Exception {
    String batch =
        "{\"site\":\"tuvi\",\"views\":[{\"day\":\"2026-12-11\",\"path\":\"/vi/la-so\","
            + "\"referrer\":\"google\",\"device\":\"mobile\",\"count\":3}],"
            + "\"visitors\":[{\"day\":\"2026-12-11\",\"hash\":\""
            + "a".repeat(64)
            + "\"}]}";

    var response = mvc.perform(json("/internal/page-views", batch)).andReturn().getResponse();

    assertThat(response.getStatus()).isEqualTo(204);
    assertThat(
            ContractSupport.componentSchema("PageViewBatch")
                .validate(JsonMapper.shared().readTree(batch)))
        .isEmpty();
    assertThat(
            mvc.perform(json("/internal/page-views", "{\"site\":\"x\"}"))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(400);
  }

  private static MockHttpServletRequestBuilder json(String path, String body) {
    return post(path).contentType(MediaType.APPLICATION_JSON).content(body);
  }

  private static JsonNode body(ResultActions result, int status) throws Exception {
    var response = result.andReturn().getResponse();
    assertThat(response.getStatus()).isEqualTo(status);
    return JsonMapper.shared().readTree(response.getContentAsString());
  }
}
