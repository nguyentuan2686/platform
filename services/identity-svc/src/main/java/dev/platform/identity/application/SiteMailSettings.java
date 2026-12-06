package dev.platform.identity.application;

import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.SiteMail;
import java.util.Objects;

/** The mail settings of each site (sender, link base, brand), configured per site via env. */
public record SiteMailSettings(SiteMail tuvi, SiteMail astro) {

  public SiteMailSettings {
    Objects.requireNonNull(tuvi, "tuvi");
    Objects.requireNonNull(astro, "astro");
    if (astro.brand() == null || astro.brand().isBlank()) {
      throw new IllegalArgumentException("astro mail brand is required");
    }
  }

  public SiteMail of(Site site) {
    return switch (site) {
      case TUVI -> tuvi;
      case ASTRO -> astro;
    };
  }
}
