package dev.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import dev.platform.identity.domain.Username;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

/** Facebook login (never matched by email) and linking providers to a logged-in account. */
class ProviderLinkUseCaseTest {

  static final Instant T0 = Instant.parse("2026-11-29T10:00:00Z");
  static final URI REDIRECT = URI.create("http://localhost:3001/vi/dang-nhap/facebook");

  InMemoryPorts.Accounts accounts = new InMemoryPorts.Accounts();
  InMemoryPorts.Sessions sessions = new InMemoryPorts.Sessions();
  InMemoryPorts.OidcLogins logins = new InMemoryPorts.OidcLogins();
  InMemoryPorts.FakeOidc facebook = new InMemoryPorts.FakeOidc();
  InMemoryPorts.FakeOidc google = new InMemoryPorts.FakeOidc();
  InMemoryPorts.Merges merges = new InMemoryPorts.Merges();
  InMemoryPorts.Grants grants = new InMemoryPorts.Grants();
  InMemoryPorts.Credentials credentials = new InMemoryPorts.Credentials();
  MagicLinkUseCaseTest.MutableClock clock = new MagicLinkUseCaseTest.MutableClock(T0);
  OidcLoginUseCase fb;
  OidcLoginUseCase gg;

  @BeforeEach
  void setUp() {
    facebook.provider = LoginProvider.FACEBOOK;
    facebook.claims =
        new IdTokenClaims("1001", new Email("user@example.com"), true, null, " Tuấn ");
    google.claims = new IdTokenClaims("g-1", new Email("user@example.com"), true, null);
    fb = useCase(facebook);
    gg = useCase(google);
  }

  private OidcLoginUseCase useCase(InMemoryPorts.FakeOidc port) {
    return new OidcLoginUseCase(
        accounts,
        sessions,
        logins,
        port,
        merges,
        grants,
        clock,
        new SecureRandom(),
        Set.of(REDIRECT),
        TransactionOperations.withoutTransaction(),
        credentials);
  }

  private String googleNonce(String state) {
    google.claims =
        new IdTokenClaims(
            google.claims.subject(), google.claims.email(), true, logins.saved.get(state).nonce());
    return state;
  }

  @Test
  void first_facebook_login_creates_an_account_with_the_free_email_and_name() {
    String state = fb.start(REDIRECT, Optional.empty()).state();

    LoginResult result = fb.callback("code", state, Optional.empty());

    UUID id = result.session().subject().id();
    assertThat(result.created()).isTrue();
    assertThat(accounts.findEmail(id)).contains(new Email("user@example.com"));
    assertThat(accounts.displayNames).containsEntry(id, "Tuấn");
    assertThat(accounts.findByIdentity(Site.TUVI, LoginProvider.FACEBOOK, "1001")).contains(id);
    assertThat(grants.bonuses).containsExactly(id);
    assertThat(logins.saved.get(state).provider()).isEqualTo(LoginProvider.FACEBOOK);

    LoginResult again =
        fb.callback("code", fb.start(REDIRECT, Optional.empty()).state(), Optional.empty());
    assertThat(again.created()).isFalse();
    assertThat(again.session().subject()).isEqualTo(new Subject.Account(id));
  }

  @Test
  void facebook_never_enters_an_existing_account_with_the_same_email() {
    UUID existing = accounts.upsert(Site.TUVI, new Email("user@example.com"), T0).id();

    LoginResult result =
        fb.callback("code", fb.start(REDIRECT, Optional.empty()).state(), Optional.empty());

    assertThat(result.session().subject().id()).isNotEqualTo(existing);
    assertThat(accounts.findEmail(result.session().subject().id())).isEmpty();
    assertThat(accounts.findEmail(existing)).contains(new Email("user@example.com"));
  }

  @Test
  void a_state_of_another_provider_or_a_link_state_never_logs_in() {
    String googleState = gg.start(REDIRECT, Optional.empty()).state();
    assertThatThrownBy(() -> fb.callback("code", googleState, Optional.empty()))
        .isInstanceOf(UnauthenticatedException.class);

    UUID account = accounts.create(Site.TUVI, null, null, T0);
    String link = fb.startLink(REDIRECT, account).state();
    assertThatThrownBy(() -> fb.callback("code", link, Optional.empty()))
        .isInstanceOf(UnauthenticatedException.class);
    assertThat(sessions.stored).isEmpty();
  }

  @Test
  void a_logged_in_account_links_facebook_and_then_logs_in_with_it() {
    UUID account = accounts.create(Site.TUVI, null, null, T0);
    String state = fb.startLink(REDIRECT, account).state();
    assertThat(logins.saved.get(state).linkAccountId()).isEqualTo(account);

    fb.completeLink("code", state, account);

    assertThat(accounts.findByIdentity(Site.TUVI, LoginProvider.FACEBOOK, "1001"))
        .contains(account);
    LoginResult login =
        fb.callback("code", fb.start(REDIRECT, Optional.empty()).state(), Optional.empty());
    assertThat(login.session().subject()).isEqualTo(new Subject.Account(account));
    assertThat(grants.bonuses).isEmpty();
  }

  @Test
  void linking_needs_the_same_account_and_never_moves_an_identity() {
    UUID a = accounts.create(Site.TUVI, null, null, T0);
    UUID b = accounts.create(Site.TUVI, null, null, T0);
    String forA = fb.startLink(REDIRECT, a).state();
    assertThatThrownBy(() -> fb.completeLink("code", forA, b))
        .isInstanceOf(UnauthenticatedException.class);

    accounts.linkIdentity(a, LoginProvider.FACEBOOK, "1001", T0);
    String forB = fb.startLink(REDIRECT, b).state();
    assertThatThrownBy(() -> fb.completeLink("code", forB, b))
        .isInstanceOf(LoginMethodConflictException.class)
        .extracting(e -> ((LoginMethodConflictException) e).reason())
        .isEqualTo(LoginMethodConflictException.Reason.IDENTITY_IN_USE);
    assertThat(accounts.findByIdentity(Site.TUVI, LoginProvider.FACEBOOK, "1001")).contains(a);

    String again = fb.startLink(REDIRECT, a).state();
    fb.completeLink("code", again, a); // already linked to a: no-op

    accounts.linkIdentity(b, LoginProvider.FACEBOOK, "other", T0);
    facebook.claims = new IdTokenClaims("2002", null, false, null, null);
    String third = fb.startLink(REDIRECT, b).state();
    assertThatThrownBy(() -> fb.completeLink("code", third, b))
        .isInstanceOf(LoginMethodConflictException.class)
        .extracting(e -> ((LoginMethodConflictException) e).reason())
        .isEqualTo(LoginMethodConflictException.Reason.PROVIDER_ALREADY_LINKED);
  }

  @Test
  void a_password_account_links_google_with_the_nonce_checked() {
    UUID account = accounts.create(Site.TUVI, null, null, T0);
    String state = googleNonce(gg.startLink(REDIRECT, account).state());

    gg.completeLink("code", state, account);

    assertThat(accounts.findByIdentity(Site.TUVI, LoginProvider.GOOGLE, "g-1")).contains(account);
  }

  @Test
  void unlink_keeps_at_least_one_way_in() {
    UUID account = accounts.create(Site.TUVI, null, null, T0);
    accounts.linkIdentity(account, LoginProvider.FACEBOOK, "1001", T0);
    assertThatThrownBy(() -> fb.unlink(account))
        .isInstanceOf(LoginMethodConflictException.class)
        .extracting(e -> ((LoginMethodConflictException) e).reason())
        .isEqualTo(LoginMethodConflictException.Reason.LAST_LOGIN_METHOD);

    accounts.linkIdentity(account, LoginProvider.GOOGLE, "g-1", T0);
    fb.unlink(account);
    assertThat(accounts.findByIdentity(Site.TUVI, LoginProvider.FACEBOOK, "1001")).isEmpty();

    credentials.insert(account, new Username("tuan"), "h:x", null, T0);
    gg.unlink(account);
    assertThat(accounts.identities(account)).isEmpty();
  }

  @Test
  void a_disabled_provider_answers_not_configured_and_names_itself() {
    facebook.enabled = false;
    assertThat(fb.enabled()).isFalse();
    assertThat(fb.provider()).isEqualTo(LoginProvider.FACEBOOK);
    assertThatThrownBy(() -> fb.start(REDIRECT, Optional.empty()))
        .isInstanceOf(OidcUnavailableException.class)
        .hasMessage("Facebook login is not configured");
  }

  @Test
  void a_google_name_fills_an_empty_display_name_but_never_replaces_one() {
    google.claims =
        new IdTokenClaims("g-2", new Email("named@example.com"), true, null, "  Nguyễn   An ");
    String state = googleNonce(gg.start(REDIRECT, Optional.empty()).state());
    google.claims =
        new IdTokenClaims(
            "g-2", new Email("named@example.com"), true, google.claims.nonce(), "  Nguyễn   An ");
    UUID id = gg.callback("code", state, Optional.empty()).session().subject().id();
    assertThat(accounts.displayNames).containsEntry(id, "Nguyễn An");

    accounts.setDisplayName(id, "Tên tự đặt");
    String again = gg.start(REDIRECT, Optional.empty()).state();
    google.claims =
        new IdTokenClaims(
            "g-2", new Email("named@example.com"), true, logins.saved.get(again).nonce(), "Other");
    gg.callback("code", again, Optional.empty());
    assertThat(accounts.displayNames).containsEntry(id, "Tên tự đặt");
  }

  @Test
  void a_long_facebook_name_is_cut_to_60_characters() {
    facebook.claims = new IdTokenClaims("3003", null, false, null, "ữ".repeat(80));

    LoginResult result =
        fb.callback("code", fb.start(REDIRECT, Optional.empty()).state(), Optional.empty());

    assertThat(accounts.displayNames.get(result.session().subject().id())).hasSize(60);
  }
}
