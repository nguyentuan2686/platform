package dev.platform.identity.adapter.out.mail;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.identity.adapter.out.mail.MailTemplates.Mail;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.SiteMail.Kind;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class MailTemplatesTest {

  static final URI LINK = URI.create("https://x.test/vi/p?token=abc");
  static final String BRAND = "Star Keeper";

  private static Mail tuvi(Kind kind) {
    return MailTemplates.render(Site.TUVI, kind, "vi", null, LINK);
  }

  private static Mail astro(Kind kind, String lang) {
    return MailTemplates.render(Site.ASTRO, kind, lang, BRAND, LINK);
  }

  @Test
  void the_three_tuvi_mails_are_unchanged() {
    assertThat(tuvi(Kind.MAGIC_LINK))
        .isEqualTo(
            new Mail(
                "Đăng nhập xem tử vi",
                "Nhấn vào liên kết để đăng nhập: "
                    + LINK
                    + "\n\nLưu ý: liên kết dùng một lần, hết hạn sau 15 phút.\n"));
    assertThat(tuvi(Kind.VERIFY_EMAIL))
        .isEqualTo(
            new Mail(
                "Xác minh email - xem tử vi",
                "Nhấn vào liên kết để xác minh email cho tài khoản xem tử vi: "
                    + LINK
                    + "\n\nLiên kết dùng một lần, hết hạn sau 24 giờ. Nếu con không tạo tài khoản,"
                    + " hãy bỏ qua thư này.\n"));
    assertThat(tuvi(Kind.PASSWORD_RESET))
        .isEqualTo(
            new Mail(
                "Đặt lại mật khẩu - xem tử vi",
                "Nhấn vào liên kết để đặt lại mật khẩu: "
                    + LINK
                    + "\n\nLiên kết dùng một lần, hết hạn sau 30 phút. Nếu con không yêu cầu,"
                    + " hãy bỏ qua thư này: mật khẩu cũ vẫn giữ nguyên.\n"));
  }

  @Test
  void findMailsNameTheFindBrandAndKeepTheLink() {
    for (Kind kind : Kind.values()) {
      Mail mail = MailTemplates.render(Site.FIND, kind, "vi", "Find Anything", LINK);
      assertThat(mail.subject()).contains("Find Anything");
      assertThat(mail.body()).contains("Find Anything").contains(LINK.toString());
    }
  }

  @Test
  void the_tuvi_mails_ignore_the_language() {
    for (Kind kind : Kind.values()) {
      assertThat(MailTemplates.render(Site.TUVI, kind, "en", null, LINK)).isEqualTo(tuvi(kind));
    }
  }

  @Test
  void the_three_astro_vietnamese_mails_name_the_brand() {
    assertThat(astro(Kind.MAGIC_LINK, "vi"))
        .isEqualTo(
            new Mail(
                "Đăng nhập Star Keeper",
                "Nhấn vào liên kết để đăng nhập Star Keeper: "
                    + LINK
                    + "\n\nLưu ý: liên kết dùng một lần, hết hạn sau 15 phút.\n"));
    assertThat(astro(Kind.VERIFY_EMAIL, "vi"))
        .isEqualTo(
            new Mail(
                "Xác minh email - Star Keeper",
                "Nhấn vào liên kết để xác minh email cho tài khoản Star Keeper: "
                    + LINK
                    + "\n\nLiên kết dùng một lần, hết hạn sau 24 giờ. Nếu bạn không tạo tài khoản,"
                    + " hãy bỏ qua thư này.\n"));
    assertThat(astro(Kind.PASSWORD_RESET, "vi"))
        .isEqualTo(
            new Mail(
                "Đặt lại mật khẩu - Star Keeper",
                "Nhấn vào liên kết để đặt lại mật khẩu Star Keeper: "
                    + LINK
                    + "\n\nLiên kết dùng một lần, hết hạn sau 30 phút. Nếu bạn không yêu cầu,"
                    + " hãy bỏ qua thư này: mật khẩu cũ vẫn giữ nguyên.\n"));
  }

  @Test
  void the_three_astro_english_mails() {
    assertThat(astro(Kind.MAGIC_LINK, "en"))
        .isEqualTo(
            new Mail(
                "Sign in to Star Keeper",
                "Open this link to sign in to Star Keeper: "
                    + LINK
                    + "\n\nThe link works once and expires in 15 minutes.\n"));
    assertThat(astro(Kind.VERIFY_EMAIL, "en"))
        .isEqualTo(
            new Mail(
                "Verify your email - Star Keeper",
                "Open this link to verify the email of your Star Keeper account: "
                    + LINK
                    + "\n\nThe link works once and expires in 24 hours. If you did not create an"
                    + " account, ignore this mail.\n"));
    assertThat(astro(Kind.PASSWORD_RESET, "en"))
        .isEqualTo(
            new Mail(
                "Reset your password - Star Keeper",
                "Open this link to reset your Star Keeper password: "
                    + LINK
                    + "\n\nThe link works once and expires in 30 minutes. If you did not ask for it,"
                    + " ignore this mail: your old password still works.\n"));
  }

  @ParameterizedTest
  @EnumSource(Kind.class)
  void other_astro_languages_fall_back_to_vietnamese(Kind kind) {
    assertThat(astro(kind, "zh-Hant")).isEqualTo(astro(kind, "vi"));
  }

  @ParameterizedTest
  @EnumSource(Kind.class)
  void no_astro_text_speaks_like_tuvi(Kind kind) {
    for (String lang : new String[] {"vi", "en", "zh-Hant"}) {
      Mail mail = astro(kind, lang);
      assertThat(mail.subject() + "\n" + mail.body())
          .doesNotContainIgnoringCase("tử vi")
          .doesNotContainIgnoringCase("xemtuvingay")
          .doesNotContain(" con ")
          .doesNotContain("no-reply@localhost");
    }
  }
}
