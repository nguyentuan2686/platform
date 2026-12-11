package dev.platform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class AdminPolicyTest {

  static final Username ADMIN = new Username("local-test-admin");
  static final Email ADMIN_EMAIL = new Email("admin@example.test");
  static final Optional<Username> NO_NAME = Optional.empty();
  static final Optional<Email> NO_EMAIL = Optional.empty();

  @Test
  void only_a_listed_username_on_the_tuvi_site_is_an_admin() {
    AdminPolicy policy = AdminPolicy.parse(" Local-Test-Admin , other.admin ,", "", 200);

    assertThat(policy.isAdmin(Site.TUVI, Optional.of(ADMIN), NO_EMAIL)).isTrue();
    assertThat(policy.isAdmin(Site.TUVI, Optional.of(new Username("LOCAL-TEST-ADMIN")), NO_EMAIL))
        .isTrue();
    assertThat(policy.isAdmin(Site.TUVI, Optional.of(new Username("other.admin")), NO_EMAIL))
        .isTrue();
    // same username on the astrology site, a name outside the list, an account without a username
    assertThat(policy.isAdmin(Site.ASTRO, Optional.of(ADMIN), NO_EMAIL)).isFalse();
    assertThat(policy.isAdmin(Site.TUVI, Optional.of(new Username("local-test-admin2")), NO_EMAIL))
        .isFalse();
    assertThat(policy.isAdmin(Site.TUVI, NO_NAME, NO_EMAIL)).isFalse();
    assertThat(policy.isAdmin(null, Optional.of(ADMIN), NO_EMAIL)).isFalse();
  }

  @Test
  void only_a_listed_verified_email_on_the_tuvi_site_is_an_admin() {
    AdminPolicy policy = AdminPolicy.parse("", "  Admin@Example.TEST ,", 200);

    assertThat(policy.isAdmin(Site.TUVI, NO_NAME, Optional.of(ADMIN_EMAIL))).isTrue();
    assertThat(policy.isAdmin(Site.TUVI, NO_NAME, Optional.of(new Email("ADMIN@example.test"))))
        .isTrue();
    assertThat(policy.isAdmin(Site.ASTRO, NO_NAME, Optional.of(ADMIN_EMAIL))).isFalse();
    assertThat(policy.isAdmin(Site.TUVI, NO_NAME, Optional.of(new Email("other@example.test"))))
        .isFalse();
    // an email list never matches a username that looks like its local part
    assertThat(policy.isAdmin(Site.TUVI, Optional.of(new Username("admin")), NO_EMAIL)).isFalse();
  }

  @Test
  void findAdminsAreSeparate() {
    AdminPolicy policy =
        AdminPolicy.parse(
            "tuvi-admin", "admin@example.test", "find-admin", "boss@example.test", 200);
    Email boss = new Email("boss@example.test");

    // a tử vi list entry is not an admin on find, and the other way round
    assertThat(policy.isAdmin(Site.FIND, NO_NAME, Optional.of(ADMIN_EMAIL))).isFalse();
    assertThat(policy.isAdmin(Site.FIND, Optional.of(new Username("tuvi-admin")), NO_EMAIL))
        .isFalse();
    assertThat(policy.isAdmin(Site.FIND, NO_NAME, Optional.of(boss))).isTrue();
    assertThat(policy.isAdmin(Site.FIND, Optional.of(new Username("find-admin")), NO_EMAIL))
        .isTrue();
    assertThat(policy.isAdmin(Site.TUVI, NO_NAME, Optional.of(boss))).isFalse();
    assertThat(policy.isAdmin(Site.TUVI, NO_NAME, Optional.of(ADMIN_EMAIL))).isTrue();
    assertThat(policy.isAdmin(Site.ASTRO, NO_NAME, Optional.of(boss))).isFalse();
    assertThat(AdminPolicy.parse("", "", "", "boss@example.test", 200).empty()).isFalse();
    assertThatThrownBy(() -> AdminPolicy.parse("", "", "not a name", "", 200))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("FIND_ADMIN_USERNAMES");
  }

  @Test
  void empty_or_missing_config_has_no_admins() {
    for (String raw : new String[] {null, "", "  ", " , ,"}) {
      AdminPolicy policy = AdminPolicy.parse(raw, raw, 200);
      assertThat(policy.empty()).isTrue();
      assertThat(policy.isAdmin(Site.TUVI, Optional.of(ADMIN), Optional.of(ADMIN_EMAIL))).isFalse();
    }
    assertThat(AdminPolicy.none().isAdmin(Site.TUVI, Optional.of(ADMIN), Optional.of(ADMIN_EMAIL)))
        .isFalse();
    assertThat(AdminPolicy.parse("local-test-admin", "", 200).empty()).isFalse();
  }

  @Test
  void a_malformed_entry_or_cap_fails_at_startup_without_echoing_it() {
    assertThatThrownBy(() -> AdminPolicy.parse("ok-name,not a name", "", 200))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ADMIN_USERNAMES has a malformed entry");
    assertThatThrownBy(() -> AdminPolicy.parse("", "admin@example.test,secret-not-mail", 200))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("ADMIN_EMAILS has a malformed entry");
    assertThatThrownBy(() -> AdminPolicy.parse("local-test-admin", "", 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void admin_use_is_free_until_the_hidden_daily_cap() {
    AdminPolicy policy = AdminPolicy.parse("local-test-admin", "", 3);

    assertThat(policy.decide(0)).isEqualTo(new ConsumeDecision.Use(CreditSource.ADMIN, null));
    assertThat(policy.decide(2)).isEqualTo(new ConsumeDecision.Use(CreditSource.ADMIN, null));
    assertThat(policy.decide(3)).isEqualTo(new ConsumeDecision.Denied("daily_cap"));
    assertThat(AdminPolicy.DEFAULT_DAILY_CAP).isEqualTo(200);
  }

  @Test
  void to_string_never_prints_the_usernames_or_emails() {
    assertThat(AdminPolicy.parse("local-test-admin", "admin@example.test", 200).toString())
        .doesNotContain("local-test-admin")
        .doesNotContain("example.test")
        .isEqualTo(
            "AdminPolicy[usernames=1, emails=1, findUsernames=0, findEmails=0, dailyCap=200]");
  }
}
