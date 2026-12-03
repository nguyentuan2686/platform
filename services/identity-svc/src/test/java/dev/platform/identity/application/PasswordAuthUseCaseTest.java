package dev.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.domain.CredentialValidationException;
import dev.platform.identity.domain.LoginProvider;
import dev.platform.identity.domain.PasswordPolicy;
import dev.platform.identity.domain.RecoveryCode;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import dev.platform.identity.domain.ThrottleScope;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class PasswordAuthUseCaseTest {

  static final Instant T0 = Instant.parse("2026-11-29T10:00:00Z");
  static final String PW = "ngựa-ô-chạy-xa";
  static final Optional<String> IP = Optional.of("203.0.113.7");

  InMemoryPorts.Accounts accounts = new InMemoryPorts.Accounts();
  InMemoryPorts.Credentials credentials = new InMemoryPorts.Credentials();
  InMemoryPorts.Sessions sessions = new InMemoryPorts.Sessions();
  InMemoryPorts.Hasher hasher = new InMemoryPorts.Hasher();
  InMemoryPorts.HumanCheck human = new InMemoryPorts.HumanCheck();
  InMemoryPorts.Throttles throttleRows = new InMemoryPorts.Throttles();
  InMemoryPorts.Merges merges = new InMemoryPorts.Merges();
  InMemoryPorts.Grants grants = new InMemoryPorts.Grants();
  InMemoryPorts.Mailer mailer = new InMemoryPorts.Mailer();
  InMemoryPorts.Tokens tokens = new InMemoryPorts.Tokens();
  MagicLinkUseCaseTest.MutableClock clock = new MagicLinkUseCaseTest.MutableClock(T0);
  PasswordPolicy policy = new PasswordPolicy(Set.of("password123"));
  PasswordAuthUseCase useCase;

  @BeforeEach
  void setUp() {
    TransactionOperations tx = TransactionOperations.withoutTransaction();
    AuthThrottles throttles = new AuthThrottles(throttleRows, new InMemoryPorts.Keyer(), clock, tx);
    AccountRecoveryUseCase recovery =
        new AccountRecoveryUseCase(
            accounts,
            credentials,
            tokens,
            new InMemoryPorts.MagicLinks(),
            sessions,
            mailer,
            hasher,
            policy,
            human,
            throttles,
            merges,
            new InMemoryPorts.Keyer(),
            clock,
            new SecureRandom(),
            InMemoryPorts.siteMail("http://localhost:3001/"),
            200,
            tx);
    useCase =
        new PasswordAuthUseCase(
            accounts,
            credentials,
            sessions,
            hasher,
            policy,
            human,
            throttles,
            merges,
            grants,
            recovery,
            clock,
            new SecureRandom(),
            tx);
  }

  private PasswordAuthUseCase.Signup signup(String username, String email, Optional<UUID> guest) {
    return useCase.signup(
        new PasswordAuthUseCase.SignupCommand(
            Site.TUVI, username, PW, email, "tok", guest, IP, "vi"));
  }

  private LoginResult login(String username, String password) {
    return useCase.login(
        new PasswordAuthUseCase.LoginCommand(
            Site.TUVI, username, password, "tok", Optional.empty(), IP));
  }

  @Test
  void the_same_username_can_sign_up_and_log_in_separately_on_each_site() {
    var tuvi = signup("both", null, Optional.empty());
    var astro =
        useCase.signup(
            new PasswordAuthUseCase.SignupCommand(
                Site.ASTRO, "both", "mật-khẩu-sao-2026", null, "tok", Optional.empty(), IP, "vi"));
    UUID tuviId = tuvi.login().session().subject().id();
    UUID astroId = astro.login().session().subject().id();
    assertThat(astroId).isNotEqualTo(tuviId);
    assertThat(grants.bonuses).containsExactly(tuviId, astroId);

    for (int attempt = 0; attempt < ThrottleScope.LOGIN_USER.threshold(); attempt++) {
      assertThatThrownBy(() -> login("both", "wrong-password"))
          .isInstanceOf(UnauthenticatedException.class);
    }
    assertThatThrownBy(() -> login("both", PW)).isInstanceOf(ThrottledException.class);
    assertThatThrownBy(
            () ->
                useCase.login(
                    new PasswordAuthUseCase.LoginCommand(
                        Site.ASTRO, "both", PW, "tok", Optional.empty(), IP)))
        .isInstanceOf(UnauthenticatedException.class);
    var login =
        useCase.login(
            new PasswordAuthUseCase.LoginCommand(
                Site.ASTRO, "both", "mật-khẩu-sao-2026", "tok", Optional.empty(), IP));
    assertThat(login.session().subject().id()).isEqualTo(astroId);
    assertThat(sessions.findActive(login.session().token().sha256(), Site.ASTRO, T0)).isPresent();
    assertThat(sessions.findActive(login.session().token().sha256(), Site.TUVI, T0)).isEmpty();
  }

  @Test
  void signup_creates_account_credential_bonus_session_and_recovery_code() {
    UUID guest = UUID.randomUUID();

    PasswordAuthUseCase.Signup s = signup("Tuan.NA", null, Optional.of(guest));

    UUID account = s.login().session().subject().id();
    assertThat(s.login().created()).isTrue();
    assertThat(s.email()).isEqualTo(EmailVerification.NONE);
    assertThat(credentials.byAccount.get(account).username().value()).isEqualTo("tuan.na");
    assertThat(credentials.byAccount.get(account).passwordHash()).isEqualTo("h:" + PW);
    assertThat(credentials.byAccount.get(account).recoverySha256())
        .isEqualTo(s.recoveryCode().sha256());
    assertThat(grants.bonuses).containsExactly(account);
    assertThat(merges.merged).hasSize(1);
    assertThat(merges.merged.get(0)).containsExactly(guest, account);
    assertThat(accounts.findEmail(account)).isEmpty();
    assertThat(human.tokens).containsExactly("tok");
  }

  @Test
  void signup_with_email_keeps_it_pending_and_mails_a_verification_link() {
    PasswordAuthUseCase.Signup s = signup("tuan", "Tuan@Example.com", Optional.empty());

    UUID account = s.login().session().subject().id();
    assertThat(s.email()).isEqualTo(EmailVerification.SENT);
    assertThat(accounts.findEmail(account)).isEmpty();
    assertThat(credentials.byAccount.get(account).pendingEmail().value())
        .isEqualTo("tuan@example.com");
    assertThat(mailer.verifications).hasSize(1);
    assertThat(mailer.verifications.get(0).link().toString())
        .startsWith("http://localhost:3001/vi/tai-khoan/xac-minh-email?token=");
  }

  @Test
  void signup_succeeds_when_the_verification_mail_cannot_be_sent() {
    mailer.fail = true;

    PasswordAuthUseCase.Signup s = signup("tuan", "tuan@example.com", Optional.empty());

    assertThat(s.email()).isEqualTo(EmailVerification.NOT_SENT);
    assertThat(sessions.stored).hasSize(1);
  }

  @Test
  void signup_rejects_a_taken_username_bad_input_and_a_failed_bot_check() {
    signup("tuan", null, Optional.empty());

    assertThatThrownBy(() -> signup("TUAN", null, Optional.empty()))
        .isInstanceOf(LoginMethodConflictException.class)
        .extracting(e -> ((LoginMethodConflictException) e).reason())
        .isEqualTo(LoginMethodConflictException.Reason.USERNAME_TAKEN);
    assertThatThrownBy(() -> signup("a", null, Optional.empty()))
        .isInstanceOf(CredentialValidationException.class);
    assertThatThrownBy(() -> signup("other", "not-an-email", Optional.empty()))
        .isInstanceOf(CredentialValidationException.class)
        .extracting(e -> ((CredentialValidationException) e).field())
        .isEqualTo("email");
    assertThatThrownBy(
            () ->
                useCase.signup(
                    new PasswordAuthUseCase.SignupCommand(
                        Site.TUVI,
                        "other",
                        "password123",
                        null,
                        "tok",
                        Optional.empty(),
                        IP,
                        "vi")))
        .isInstanceOf(CredentialValidationException.class);
    human.reject = true;
    assertThatThrownBy(() -> signup("other", null, Optional.empty()))
        .isInstanceOf(HumanCheckFailedException.class);
    assertThat(credentials.byAccount).hasSize(1);
  }

  @Test
  void signups_from_one_client_are_throttled() {
    for (int i = 0; i < ThrottleScope.SIGNUP_IP.threshold(); i++) {
      signup("user" + i, null, Optional.empty());
    }

    assertThatThrownBy(() -> signup("one-more", null, Optional.empty()))
        .isInstanceOf(ThrottledException.class);
  }

  @Test
  void login_opens_a_session_and_merges_the_guest() {
    UUID account = signup("tuan", null, Optional.empty()).login().session().subject().id();
    UUID guest = UUID.randomUUID();

    LoginResult result =
        useCase.login(
            new PasswordAuthUseCase.LoginCommand(
                Site.TUVI, " Tuan ", PW, "tok", Optional.of(guest), IP));

    assertThat(result.created()).isFalse();
    assertThat(result.session().subject()).isEqualTo(new Subject.Account(account));
    assertThat(merges.merged.get(merges.merged.size() - 1)).containsExactly(guest, account);
  }

  @Test
  void unknown_user_and_wrong_password_fail_the_same_way_after_hashing_work() {
    signup("tuan", null, Optional.empty());

    assertThatThrownBy(() -> login("tuan", "wrong-password"))
        .isInstanceOf(UnauthenticatedException.class);
    assertThatThrownBy(() -> login("nobody", PW)).isInstanceOf(UnauthenticatedException.class);
    assertThatThrownBy(() -> login("x", PW)).isInstanceOf(UnauthenticatedException.class);

    assertThat(hasher.verifies).isEqualTo(1);
    assertThat(hasher.burns).isEqualTo(2);
  }

  @Test
  void repeated_failures_lock_known_and_unknown_usernames_alike_and_the_lock_ends() {
    signup("tuan", null, Optional.empty());
    for (int i = 0; i < ThrottleScope.LOGIN_USER.threshold(); i++) {
      assertThatThrownBy(() -> login("tuan", "wrong-password"))
          .isInstanceOf(UnauthenticatedException.class);
      assertThatThrownBy(() -> login("ghost", "wrong-password"))
          .isInstanceOf(UnauthenticatedException.class);
    }

    assertThatThrownBy(() -> login("tuan", PW)).isInstanceOf(ThrottledException.class);
    assertThatThrownBy(() -> login("ghost", PW)).isInstanceOf(ThrottledException.class);

    clock.advance(Duration.ofSeconds(31));
    assertThat(login("tuan", PW).session()).isNotNull();
    assertThat(
            throttleRows.read(ThrottleScope.LOGIN_USER, new InMemoryPorts.Keyer().key("user:tuan")))
        .isEqualTo(dev.platform.identity.domain.ThrottleState.NONE);
  }

  @Test
  void change_password_checks_the_current_one_and_revokes_other_sessions() {
    PasswordAuthUseCase.Signup s = signup("tuan", null, Optional.empty());
    UUID account = s.login().session().subject().id();
    LoginResult other = login("tuan", PW);
    byte[] current = s.login().session().token().sha256();

    assertThatThrownBy(
            () -> useCase.changePassword(account, current, "nope-nope-nope", "mới-đủ-dài-123"))
        .isInstanceOf(WrongPasswordException.class);
    useCase.changePassword(account, current, PW, "mới-đủ-dài-123");

    assertThat(credentials.byAccount.get(account).passwordHash()).isEqualTo("h:mới-đủ-dài-123");
    assertThat(sessions.findActive(current, Site.TUVI, T0)).isPresent();
    assertThat(sessions.findActive(other.session().token().sha256(), Site.TUVI, T0)).isEmpty();
  }

  @Test
  void a_provider_account_adds_a_credential_once() {
    UUID account = accounts.create(Site.TUVI, null, null, T0);

    RecoveryCode code = useCase.addCredential(account, "fbuser", PW);

    assertThat(credentials.byAccount.get(account).recoverySha256()).isEqualTo(code.sha256());
    assertThatThrownBy(() -> useCase.addCredential(account, "fbuser2", PW))
        .isInstanceOf(LoginMethodConflictException.class);
    UUID another = accounts.create(Site.TUVI, null, null, T0);
    assertThatThrownBy(() -> useCase.addCredential(another, "FBUSER", PW))
        .isInstanceOf(LoginMethodConflictException.class)
        .extracting(e -> ((LoginMethodConflictException) e).reason())
        .isEqualTo(LoginMethodConflictException.Reason.USERNAME_TAKEN);
  }

  @Test
  void regenerating_the_recovery_code_needs_the_password_and_replaces_the_old_one() {
    PasswordAuthUseCase.Signup s = signup("tuan", null, Optional.empty());
    UUID account = s.login().session().subject().id();

    assertThatThrownBy(() -> useCase.regenerateRecoveryCode(account, "wrong-password"))
        .isInstanceOf(WrongPasswordException.class);
    RecoveryCode fresh = useCase.regenerateRecoveryCode(account, PW);

    assertThat(fresh).isNotEqualTo(s.recoveryCode());
    assertThat(credentials.byAccount.get(account).recoverySha256()).isEqualTo(fresh.sha256());
    UUID noCredential = accounts.create(Site.TUVI, null, null, T0);
    assertThatThrownBy(() -> useCase.regenerateRecoveryCode(noCredential, PW))
        .isInstanceOf(LoginMethodConflictException.class);
  }

  @Test
  void login_methods_list_username_email_and_identities() {
    UUID account = signup("tuan", null, Optional.empty()).login().session().subject().id();
    accounts.setEmail(account, new dev.platform.identity.domain.Email("tuan@example.com"));
    accounts.linkIdentity(account, LoginProvider.FACEBOOK, "123", T0);

    LoginMethodsView view = useCase.loginMethods(account);

    assertThat(view.username()).isEqualTo("tuan");
    assertThat(view.hasPassword()).isTrue();
    assertThat(view.hasRecoveryCode()).isTrue();
    assertThat(view.emailMasked()).isEqualTo("t***@e***.com");
    assertThat(view.pendingEmailMasked()).isNull();
    assertThat(view.identities())
        .extracting(AccountRepositoryPort.LinkedIdentity::provider)
        .containsExactly(LoginProvider.FACEBOOK);
  }
}
