package dev.platform.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.domain.CredentialValidationException;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.PasswordPolicy;
import dev.platform.identity.domain.RecoveryCode;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import dev.platform.identity.domain.ThrottleScope;
import dev.platform.identity.domain.Username;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class AccountRecoveryUseCaseTest {

  static final Instant T0 = Instant.parse("2026-11-29T10:00:00Z");
  static final String NEW_PW = "mật-khẩu-mới-dài";
  static final Optional<String> IP = Optional.of("198.51.100.4");

  InMemoryPorts.Accounts accounts = new InMemoryPorts.Accounts();
  InMemoryPorts.Credentials credentials = new InMemoryPorts.Credentials();
  InMemoryPorts.Sessions sessions = new InMemoryPorts.Sessions();
  InMemoryPorts.Hasher hasher = new InMemoryPorts.Hasher();
  InMemoryPorts.HumanCheck human = new InMemoryPorts.HumanCheck();
  InMemoryPorts.Throttles throttleRows = new InMemoryPorts.Throttles();
  InMemoryPorts.Merges merges = new InMemoryPorts.Merges();
  InMemoryPorts.Mailer mailer = new InMemoryPorts.Mailer();
  InMemoryPorts.Tokens tokens = new InMemoryPorts.Tokens();
  InMemoryPorts.MagicLinks magicLinks = new InMemoryPorts.MagicLinks();
  MagicLinkUseCaseTest.MutableClock clock = new MagicLinkUseCaseTest.MutableClock(T0);
  AccountRecoveryUseCase useCase;
  UUID account;
  RecoveryCode code;

  @BeforeEach
  void setUp() {
    TransactionOperations tx = TransactionOperations.withoutTransaction();
    useCase = build(200, tx);
    account = accounts.create(null, null, T0);
    code = RecoveryCode.generate(new SecureRandom());
    credentials.insert(account, new Username("tuan"), "h:old-password-1", code.sha256(), T0);
  }

  private AccountRecoveryUseCase build(int dailyCap, TransactionOperations tx) {
    return new AccountRecoveryUseCase(
        accounts,
        credentials,
        tokens,
        magicLinks,
        sessions,
        mailer,
        hasher,
        new PasswordPolicy(Set.of()),
        human,
        new AuthThrottles(throttleRows, new InMemoryPorts.Keyer(), clock, tx),
        merges,
        new InMemoryPorts.Keyer(),
        clock,
        new SecureRandom(),
        URI.create("http://localhost:3001"),
        dailyCap,
        tx);
  }

  private AccountRecoveryUseCase.Recovered recover(String username, String typed) {
    return useCase.recover(
        new AccountRecoveryUseCase.RecoverCommand(
            username, typed, NEW_PW, "tok", Optional.empty(), IP));
  }

  private IssuedSession session() {
    return Sessions.issue(
        sessions,
        new SecureRandom(),
        new Subject.Account(account),
        Site.TUVI,
        Duration.ofDays(1),
        T0);
  }

  @Test
  void the_recovery_code_resets_the_password_once_and_is_rotated() {
    IssuedSession old = session();

    AccountRecoveryUseCase.Recovered r = recover("TUAN", code.display().toLowerCase());

    assertThat(r.login().session().subject()).isEqualTo(new Subject.Account(account));
    assertThat(credentials.byAccount.get(account).passwordHash()).isEqualTo("h:" + NEW_PW);
    assertThat(r.recoveryCode()).isNotEqualTo(code);
    assertThat(credentials.byAccount.get(account).recoverySha256())
        .isEqualTo(r.recoveryCode().sha256());
    assertThat(sessions.findActive(old.token().sha256(), Site.TUVI, T0)).isEmpty();
    assertThatThrownBy(() -> recover("tuan", code.display()))
        .isInstanceOf(UnauthenticatedException.class);
  }

  @Test
  void a_wrong_code_and_an_unknown_user_fail_alike_and_are_throttled() {
    for (int i = 0; i < ThrottleScope.RECOVER_USER.threshold(); i++) {
      assertThatThrownBy(() -> recover("tuan", "00000-00000-00000-00000"))
          .isInstanceOf(UnauthenticatedException.class);
      assertThatThrownBy(() -> recover("ghost", code.display()))
          .isInstanceOf(UnauthenticatedException.class);
    }
    assertThatThrownBy(() -> recover("tuan", code.display()))
        .isInstanceOf(ThrottledException.class);
    assertThatThrownBy(() -> recover("ghost", "garbage")).isInstanceOf(ThrottledException.class);
    assertThat(credentials.byAccount.get(account).passwordHash()).isEqualTo("h:old-password-1");
  }

  @Test
  void a_weak_new_password_is_refused_before_the_code_is_checked() {
    assertThatThrownBy(
            () ->
                useCase.recover(
                    new AccountRecoveryUseCase.RecoverCommand(
                        "tuan", code.display(), "short", "tok", Optional.empty(), IP)))
        .isInstanceOf(CredentialValidationException.class);
    assertThat(recover("tuan", code.display()).login()).isNotNull();
  }

  @Test
  void reset_mail_goes_only_to_a_verified_email_and_the_link_works_once() {
    useCase.requestReset("tuan", "vi", "tok", IP);
    assertThat(mailer.resets).isEmpty(); // no verified email yet

    accounts.setEmail(account, new Email("tuan@example.com"));
    useCase.requestReset("Tuan@Example.com", "vi", "tok", IP);
    useCase.requestReset("nobody", "vi", "tok", IP);
    useCase.requestReset("not@an@email", "vi", "tok", IP);

    assertThat(mailer.resets).hasSize(1);
    String token = InMemoryPorts.Mailer.tokenOf(mailer.resets.get(0));
    assertThat(mailer.resets.get(0).link().toString())
        .startsWith("http://localhost:3001/vi/dang-nhap/dat-lai-mat-khau?token=");
    IssuedSession old = session();

    LoginResult login = useCase.resetPassword(token, NEW_PW, Optional.empty());

    assertThat(login.session().subject()).isEqualTo(new Subject.Account(account));
    assertThat(credentials.byAccount.get(account).passwordHash()).isEqualTo("h:" + NEW_PW);
    assertThat(sessions.findActive(old.token().sha256(), Site.TUVI, T0)).isEmpty();
    assertThatThrownBy(() -> useCase.resetPassword(token, NEW_PW, Optional.empty()))
        .isInstanceOf(UnauthenticatedException.class);
    assertThatThrownBy(() -> useCase.resetPassword("bad", NEW_PW, Optional.empty()))
        .isInstanceOf(UnauthenticatedException.class);
  }

  @Test
  void a_reset_link_with_a_weak_password_is_not_burned() {
    accounts.setEmail(account, new Email("tuan@example.com"));
    useCase.requestReset("tuan", "vi", "tok", IP);
    String token = InMemoryPorts.Mailer.tokenOf(mailer.resets.get(0));

    assertThatThrownBy(() -> useCase.resetPassword(token, "tuan-is-me-123", Optional.empty()))
        .isInstanceOf(CredentialValidationException.class);
    assertThat(useCase.resetPassword(token, NEW_PW, Optional.empty())).isNotNull();
  }

  @Test
  void reset_mail_failures_are_swallowed_and_limits_are_silent() {
    accounts.setEmail(account, new Email("tuan@example.com"));
    mailer.fail = true;
    useCase.requestReset("tuan", "vi", "tok", IP);
    mailer.fail = false;
    useCase.requestReset("tuan", "vi", "tok", IP);
    useCase.requestReset("tuan", "vi", "tok", IP);
    useCase.requestReset("tuan", "vi", "tok", IP); // fourth in 15 min: silently dropped

    assertThat(mailer.resets).hasSize(2);
    assertThat(tokens.saved).hasSize(3);
  }

  @Test
  void the_global_daily_cap_counts_magic_links_too_and_is_checked_before_any_lookup() {
    useCase = build(1, TransactionOperations.withoutTransaction());
    tokens.save(
        new AccountTokenRepositoryPort.PendingToken(
            new byte[32],
            account,
            AccountTokenRepositoryPort.Purpose.RESET_PASSWORD,
            null,
            null,
            T0.minusSeconds(1),
            T0.plusSeconds(60)));

    assertThatThrownBy(() -> useCase.requestReset("nobody", "vi", "tok", IP))
        .isInstanceOf(MailCapReachedException.class);
    assertThat(useCase.sendVerification(account, new Email("a@b.co"), "vi", IP))
        .isEqualTo(EmailVerification.NOT_SENT);
  }

  @Test
  void the_bot_check_guards_reset_requests() {
    human.reject = true;
    assertThatThrownBy(() -> useCase.requestReset("tuan", "vi", "", IP))
        .isInstanceOf(HumanCheckFailedException.class);
  }

  @Test
  void verifying_an_email_makes_it_the_account_email_but_never_takes_one_over() {
    assertThat(useCase.changeEmail(account, "Tuan@Example.com", "vi", IP))
        .isEqualTo(EmailVerification.SENT);
    String token = InMemoryPorts.Mailer.tokenOf(mailer.verifications.get(0));
    assertThat(credentials.byAccount.get(account).pendingEmail()).isNotNull();

    useCase.verifyEmail(token);

    assertThat(accounts.findEmail(account)).contains(new Email("tuan@example.com"));
    assertThat(credentials.byAccount.get(account).pendingEmail()).isNull();
    assertThatThrownBy(() -> useCase.verifyEmail(token))
        .isInstanceOf(UnauthenticatedException.class);

    UUID other = accounts.create(null, null, T0);
    credentials.insert(other, new Username("other"), "h:x", null, T0);
    useCase.changeEmail(other, "tuan@example.com", "vi", IP);
    String second = InMemoryPorts.Mailer.tokenOf(mailer.verifications.get(1));
    assertThatThrownBy(() -> useCase.verifyEmail(second))
        .isInstanceOf(LoginMethodConflictException.class)
        .extracting(e -> ((LoginMethodConflictException) e).reason())
        .isEqualTo(LoginMethodConflictException.Reason.EMAIL_IN_USE);
    assertThat(accounts.findEmail(other)).isEmpty();
  }

  @Test
  void change_email_needs_a_credential_and_a_valid_address() {
    UUID provider = accounts.create(null, null, T0);
    assertThatThrownBy(() -> useCase.changeEmail(provider, "a@b.co", "vi", IP))
        .isInstanceOf(LoginMethodConflictException.class);
    assertThatThrownBy(() -> useCase.changeEmail(account, "nope", "vi", IP))
        .isInstanceOf(CredentialValidationException.class);
    assertThatThrownBy(() -> useCase.changeEmail(account, " ", "vi", IP))
        .isInstanceOf(CredentialValidationException.class);
    assertThatThrownBy(() -> useCase.verifyEmail("garbage"))
        .isInstanceOf(UnauthenticatedException.class);
  }
}
