package dev.platform.identity.adapter.out.mail;

import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.SiteMail.Kind;
import java.net.URI;

/**
 * Subject and plain-text body of each account mail per site, kind and language. The tử vi texts are
 * Vietnamese only (as they always were) and name no brand; the astro texts name the site's brand,
 * speak to "bạn", and exist in {@code vi} and {@code en} (any other language falls back to {@code
 * vi}).
 */
final class MailTemplates {

  record Mail(String subject, String body) {}

  static final String TUVI_MAGIC_LINK_SUBJECT = "Đăng nhập xem tử vi";
  static final String TUVI_VERIFY_SUBJECT = "Xác minh email - xem tử vi";
  static final String TUVI_RESET_SUBJECT = "Đặt lại mật khẩu - xem tử vi";

  private MailTemplates() {}

  static Mail render(Site site, Kind kind, String lang, String brand, URI link) {
    return switch (site) {
      case TUVI -> tuvi(kind, link);
      case ASTRO -> "en".equals(lang) ? astroEn(kind, brand, link) : astroVi(kind, brand, link);
      case FIND -> astroVi(kind, brand, link);
    };
  }

  private static Mail tuvi(Kind kind, URI link) {
    return switch (kind) {
      case MAGIC_LINK ->
          new Mail(
              TUVI_MAGIC_LINK_SUBJECT,
              "Nhấn vào liên kết để đăng nhập: "
                  + link
                  + "\n\nLưu ý: liên kết dùng một lần, hết hạn sau 15 phút.\n");
      case VERIFY_EMAIL ->
          new Mail(
              TUVI_VERIFY_SUBJECT,
              "Nhấn vào liên kết để xác minh email cho tài khoản xem tử vi: "
                  + link
                  + "\n\nLiên kết dùng một lần, hết hạn sau 24 giờ. Nếu con không tạo tài khoản,"
                  + " hãy bỏ qua thư này.\n");
      case PASSWORD_RESET ->
          new Mail(
              TUVI_RESET_SUBJECT,
              "Nhấn vào liên kết để đặt lại mật khẩu: "
                  + link
                  + "\n\nLiên kết dùng một lần, hết hạn sau 30 phút. Nếu con không yêu cầu,"
                  + " hãy bỏ qua thư này: mật khẩu cũ vẫn giữ nguyên.\n");
    };
  }

  private static Mail astroVi(Kind kind, String brand, URI link) {
    return switch (kind) {
      case MAGIC_LINK ->
          new Mail(
              "Đăng nhập " + brand,
              "Nhấn vào liên kết để đăng nhập "
                  + brand
                  + ": "
                  + link
                  + "\n\nLưu ý: liên kết dùng một lần, hết hạn sau 15 phút.\n");
      case VERIFY_EMAIL ->
          new Mail(
              "Xác minh email - " + brand,
              "Nhấn vào liên kết để xác minh email cho tài khoản "
                  + brand
                  + ": "
                  + link
                  + "\n\nLiên kết dùng một lần, hết hạn sau 24 giờ. Nếu bạn không tạo tài khoản,"
                  + " hãy bỏ qua thư này.\n");
      case PASSWORD_RESET ->
          new Mail(
              "Đặt lại mật khẩu - " + brand,
              "Nhấn vào liên kết để đặt lại mật khẩu "
                  + brand
                  + ": "
                  + link
                  + "\n\nLiên kết dùng một lần, hết hạn sau 30 phút. Nếu bạn không yêu cầu,"
                  + " hãy bỏ qua thư này: mật khẩu cũ vẫn giữ nguyên.\n");
    };
  }

  private static Mail astroEn(Kind kind, String brand, URI link) {
    return switch (kind) {
      case MAGIC_LINK ->
          new Mail(
              "Sign in to " + brand,
              "Open this link to sign in to "
                  + brand
                  + ": "
                  + link
                  + "\n\nThe link works once and expires in 15 minutes.\n");
      case VERIFY_EMAIL ->
          new Mail(
              "Verify your email - " + brand,
              "Open this link to verify the email of your "
                  + brand
                  + " account: "
                  + link
                  + "\n\nThe link works once and expires in 24 hours."
                  + " If you did not create an account, ignore this mail.\n");
      case PASSWORD_RESET ->
          new Mail(
              "Reset your password - " + brand,
              "Open this link to reset your "
                  + brand
                  + " password: "
                  + link
                  + "\n\nThe link works once and expires in 30 minutes."
                  + " If you did not ask for it, ignore this mail:"
                  + " your old password still works.\n");
    };
  }
}
