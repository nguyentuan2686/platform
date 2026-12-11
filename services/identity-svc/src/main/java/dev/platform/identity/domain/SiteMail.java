package dev.platform.identity.domain;

import java.net.URI;

/**
 * Where one site's account mails come from and point at: the sender, the web base URL and the brand
 * the mail names ({@code null} for tử vi, whose texts name no brand). The link paths are constants
 * of each site's web app (the tử vi ones never change).
 */
public record SiteMail(String from, URI webBaseUrl, String brand) {

  /** The three account mails; each is redeemed on its own page of the site's web app. */
  public enum Kind {
    MAGIC_LINK,
    VERIFY_EMAIL,
    PASSWORD_RESET
  }

  public SiteMail {
    if (from == null || from.isBlank()) {
      throw new IllegalArgumentException("mail sender is required");
    }
    if (webBaseUrl == null || webBaseUrl.toString().isBlank()) {
      throw new IllegalArgumentException("web base URL is required");
    }
  }

  /** The page (after {@code /{lang}}) that redeems a mail of this kind on the site. */
  public static String path(Site site, Kind kind) {
    return switch (site) {
      case TUVI ->
          switch (kind) {
            case MAGIC_LINK -> "/dang-nhap/xac-nhan";
            case VERIFY_EMAIL -> "/tai-khoan/xac-minh-email";
            case PASSWORD_RESET -> "/dang-nhap/dat-lai-mat-khau";
          };
      case ASTRO ->
          switch (kind) {
            case MAGIC_LINK -> "/login/verify";
            case VERIFY_EMAIL -> "/account/verify-email";
            case PASSWORD_RESET -> "/login/reset-password";
          };
      case FIND ->
          switch (kind) {
            case MAGIC_LINK -> "/login/verify";
            case VERIFY_EMAIL -> "/account/verify-email";
            case PASSWORD_RESET -> "/login/reset-password";
          };
    };
  }

  /** {@code webBaseUrl/lang<path>?token=<token>}; a trailing slash on the base is not doubled. */
  public URI link(Site site, Kind kind, String lang, String token) {
    String base = webBaseUrl.toString();
    if (base.endsWith("/")) {
      base = base.substring(0, base.length() - 1);
    }
    return URI.create(base + "/" + lang + path(site, kind) + "?token=" + token);
  }
}
