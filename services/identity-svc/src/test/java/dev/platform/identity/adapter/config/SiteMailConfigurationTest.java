package dev.platform.identity.adapter.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.identity.application.SiteMailSettings;
import dev.platform.identity.domain.Site;
import java.net.URI;
import org.junit.jupiter.api.Test;

class SiteMailConfigurationTest {

  static final String TUVI_URL = "http://localhost:3001";
  static final String TUVI_FROM = "no-reply@localhost";
  static final String FIND_URL = "https://find.test";
  static final String FIND_FROM = "no-reply@find.test";

  @Test
  void builds_each_site_from_its_own_values() {
    SiteMailSettings sites =
        IdentityConfiguration.siteMail(
            TUVI_URL,
            TUVI_FROM,
            "https://astro.test",
            "no-reply@astro.test",
            "Star Keeper",
            FIND_URL,
            FIND_FROM,
            "Find Anything");

    assertThat(sites.of(Site.TUVI).from()).isEqualTo(TUVI_FROM);
    assertThat(sites.of(Site.TUVI).webBaseUrl()).isEqualTo(URI.create(TUVI_URL));
    assertThat(sites.of(Site.ASTRO).from()).isEqualTo("no-reply@astro.test");
    assertThat(sites.of(Site.ASTRO).webBaseUrl()).isEqualTo(URI.create("https://astro.test"));
    assertThat(sites.of(Site.ASTRO).brand()).isEqualTo("Star Keeper");
  }

  @Test
  void a_blank_astro_url_sender_or_brand_fails_startup() {
    assertThatThrownBy(
            () ->
                IdentityConfiguration.siteMail(
                    TUVI_URL, TUVI_FROM, " ", "a@astro.test", "SK", FIND_URL, FIND_FROM, "FA"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ASTRO_WEB_BASE_URL");
    assertThatThrownBy(
            () ->
                IdentityConfiguration.siteMail(
                    TUVI_URL, TUVI_FROM, "https://astro.test", "", "SK", FIND_URL, FIND_FROM, "FA"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ASTRO_MAIL_FROM");
    assertThatThrownBy(
            () ->
                IdentityConfiguration.siteMail(
                    TUVI_URL,
                    TUVI_FROM,
                    "https://astro.test",
                    "a@astro.test",
                    " ",
                    FIND_URL,
                    FIND_FROM,
                    "FA"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ASTRO_BRAND");
  }

  @Test
  void the_find_site_has_its_own_settings_and_sender() {
    SiteMailSettings sites =
        IdentityConfiguration.siteMail(
            TUVI_URL,
            TUVI_FROM,
            "https://astro.test",
            "no-reply@astro.test",
            "Star Keeper",
            FIND_URL,
            FIND_FROM,
            "Find Anything");

    assertThat(sites.of(Site.FIND).from()).isEqualTo(FIND_FROM);
    assertThat(sites.of(Site.FIND).webBaseUrl()).isEqualTo(URI.create(FIND_URL));
    assertThat(sites.of(Site.FIND).brand()).isEqualTo("Find Anything");
    assertThatThrownBy(
            () ->
                IdentityConfiguration.siteMail(
                    TUVI_URL,
                    TUVI_FROM,
                    "https://astro.test",
                    "no-reply@astro.test",
                    "SK",
                    " ",
                    FIND_FROM,
                    "FA"))
        .hasMessageContaining("FIND_WEB_BASE_URL");
    assertThatThrownBy(
            () ->
                IdentityConfiguration.siteMail(
                    TUVI_URL,
                    TUVI_FROM,
                    "https://astro.test",
                    "no-reply@astro.test",
                    "SK",
                    FIND_URL,
                    "no-reply@astro.test",
                    "FA"))
        .hasMessageContaining("FIND_MAIL_FROM");
  }

  @Test
  void the_astro_sender_must_not_be_the_tuvi_sender() {
    assertThatThrownBy(
            () ->
                IdentityConfiguration.siteMail(
                    TUVI_URL,
                    TUVI_FROM,
                    "https://astro.test",
                    "No-Reply@localhost",
                    "SK",
                    FIND_URL,
                    FIND_FROM,
                    "FA"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("ASTRO_MAIL_FROM");
  }
}
