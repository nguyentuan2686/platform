package dev.platform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SiteTest {

  @Test
  void parse_accepts_the_two_exact_keys() {
    assertThat(Site.parse("tuvi")).contains(Site.TUVI);
    assertThat(Site.parse("astro")).contains(Site.ASTRO);
    assertThat(Site.parse("find")).contains(Site.FIND);
  }

  @Test
  void parsesFind() {
    assertThat(Site.parse("find")).contains(Site.FIND);
    assertThat(Site.FIND.key()).isEqualTo("find");
    assertThat(Site.parse("FIND")).isEmpty();
  }

  @Test
  void parse_rejects_anything_else() {
    assertThat(Site.parse("TUVI")).isEmpty();
    assertThat(Site.parse("")).isEmpty();
    assertThat(Site.parse("x")).isEmpty();
    assertThat(Site.parse(" tuvi")).isEmpty();
    assertThat(Site.parse(null)).isEmpty();
  }

  @Test
  void key_round_trips() {
    assertThat(Site.TUVI.key()).isEqualTo("tuvi");
    assertThat(Site.ASTRO.key()).isEqualTo("astro");
    assertThat(Site.FIND.key()).isEqualTo("find");
    for (Site site : Site.values()) {
      assertThat(Site.parse(site.key())).contains(site);
    }
  }
}
