package dev.platform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.domain.SiteMail.Kind;
import java.net.URI;
import org.junit.jupiter.api.Test;

class SiteMailTest {

  @Test
  void tuvi_paths_are_unchanged_and_astro_has_its_own() {
    assertThat(SiteMail.path(Site.TUVI, Kind.MAGIC_LINK)).isEqualTo("/dang-nhap/xac-nhan");
    assertThat(SiteMail.path(Site.TUVI, Kind.VERIFY_EMAIL)).isEqualTo("/tai-khoan/xac-minh-email");
    assertThat(SiteMail.path(Site.TUVI, Kind.PASSWORD_RESET))
        .isEqualTo("/dang-nhap/dat-lai-mat-khau");
    assertThat(SiteMail.path(Site.ASTRO, Kind.MAGIC_LINK)).isEqualTo("/login/verify");
    assertThat(SiteMail.path(Site.ASTRO, Kind.VERIFY_EMAIL)).isEqualTo("/account/verify-email");
    assertThat(SiteMail.path(Site.ASTRO, Kind.PASSWORD_RESET)).isEqualTo("/login/reset-password");
    assertThat(SiteMail.path(Site.FIND, Kind.MAGIC_LINK)).isEqualTo("/login/verify");
    assertThat(SiteMail.path(Site.FIND, Kind.VERIFY_EMAIL)).isEqualTo("/account/verify-email");
    assertThat(SiteMail.path(Site.FIND, Kind.PASSWORD_RESET)).isEqualTo("/login/reset-password");
  }

  @Test
  void link_joins_base_lang_path_and_token_without_a_double_slash() {
    SiteMail mail = new SiteMail("no-reply@astro.test", URI.create("https://astro.test/"), "SK");

    assertThat(mail.link(Site.ASTRO, Kind.MAGIC_LINK, "en", "tok"))
        .isEqualTo(URI.create("https://astro.test/en/login/verify?token=tok"));
  }

  @Test
  void sender_and_base_url_are_required() {
    URI base = URI.create("https://astro.test");
    assertThatThrownBy(() -> new SiteMail(" ", base, "SK"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SiteMail(null, base, "SK"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SiteMail("a@b.co", null, "SK"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
