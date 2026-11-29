package dev.platform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CredentialRulesTest {

  final PasswordPolicy policy = new PasswordPolicy(Set.of("Password123", " matkhau1234 ", ""));

  @Test
  void username_is_trimmed_and_lower_cased() {
    assertThat(new Username("  Tuan.NA_86 ").value()).isEqualTo("tuan.na_86");
    assertThat(new Username("abc").value()).isEqualTo("abc");
    assertThat(new Username("a".repeat(30)).value()).hasSize(30);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "ab", "-abc", "abc-", ".abc", "a..b", "tên", "a b", "a@b", "a/b"})
  void username_rejects_bad_shapes(String raw) {
    assertThatThrownBy(() -> new Username(raw))
        .isInstanceOf(CredentialValidationException.class)
        .hasMessageNotContaining(raw.isEmpty() ? "\u0000" : raw)
        .extracting(e -> ((CredentialValidationException) e).field())
        .isEqualTo("username");
  }

  @Test
  void username_rejects_null_and_too_long_and_redacts() {
    assertThatThrownBy(() -> new Username(null)).isInstanceOf(CredentialValidationException.class);
    assertThatThrownBy(() -> new Username("a".repeat(31)))
        .isInstanceOf(CredentialValidationException.class);
    assertThat(new Username("secretname").toString()).doesNotContain("secretname");
  }

  @Test
  void password_policy_accepts_a_reasonable_password() {
    policy.check("ngựa-ô-chạy-xa", new Username("tuan"), "password");
  }

  @ParameterizedTest
  @ValueSource(strings = {"short", "aaaaaaaaaaaa", "PASSWORD123", "matkhau1234", "xxtuan1234xx"})
  void password_policy_rejects(String pw) {
    assertThatThrownBy(() -> policy.check(pw, new Username("tuan"), "new_password"))
        .isInstanceOf(CredentialValidationException.class)
        .hasMessageNotContaining(pw)
        .extracting(e -> ((CredentialValidationException) e).field())
        .isEqualTo("new_password");
  }

  @Test
  void password_policy_rejects_null_and_too_long_and_allows_no_username() {
    assertThatThrownBy(() -> policy.check(null, null, "password"))
        .isInstanceOf(CredentialValidationException.class);
    assertThatThrownBy(() -> policy.check("x".repeat(64) + "y".repeat(65), null, "password"))
        .isInstanceOf(CredentialValidationException.class);
    policy.check("dài-đủ-mười-ký-tự", null, "password");
    assertThat(PasswordPolicy.plausible("x")).isTrue();
    assertThat(PasswordPolicy.plausible("")).isFalse();
    assertThat(PasswordPolicy.plausible(null)).isFalse();
    assertThat(PasswordPolicy.plausible("x".repeat(129))).isFalse();
  }

  @Test
  void recovery_code_round_trips_through_display_and_normalization() {
    RecoveryCode code = RecoveryCode.generate(new SecureRandom());

    assertThat(code.value()).hasSize(20).matches("[0-9A-HJKMNP-TV-Z]{20}");
    assertThat(code.display()).matches("[0-9A-Z]{5}(-[0-9A-Z]{5}){3}");
    assertThat(RecoveryCode.parse(code.display().toLowerCase())).contains(code);
    assertThat(RecoveryCode.parse(" " + code.display().replace("-", " ") + " ")).contains(code);
    assertThat(code.toString()).doesNotContain(code.value());
    assertThat(code.sha256()).hasSize(32).isEqualTo(new RecoveryCode(code.value()).sha256());
  }

  @Test
  void recovery_code_maps_look_alike_letters() {
    assertThat(RecoveryCode.parse("OOOOO-IIIII-LLLLL-00000"))
        .map(RecoveryCode::value)
        .contains("00000111111111100000");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "ABC", "UUUUU-UUUUU-UUUUU-UUUUU", "00000-00000-00000-0000!"})
  void recovery_code_rejects_garbage(String typed) {
    assertThat(RecoveryCode.parse(typed)).isEmpty();
  }

  @Test
  void recovery_code_rejects_null_long_and_bad_values() {
    assertThat(RecoveryCode.parse(null)).isEmpty();
    assertThat(RecoveryCode.parse("0".repeat(65))).isEmpty();
    assertThatThrownBy(() -> new RecoveryCode("U".repeat(20)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new RecoveryCode(null)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void login_provider_parses_stored_names() {
    assertThat(LoginProvider.of(" Facebook ")).contains(LoginProvider.FACEBOOK);
    assertThat(LoginProvider.of("google")).contains(LoginProvider.GOOGLE);
    assertThat(LoginProvider.of("github")).isEmpty();
    assertThat(LoginProvider.of(null)).isEmpty();
    assertThat(LoginProvider.GOOGLE.id()).isEqualTo("google");
  }
}
