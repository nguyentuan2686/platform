package dev.platform.identity.adapter.out.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import dev.platform.identity.application.MailDeliveryException;
import dev.platform.identity.application.SiteMailSettings;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.SiteMail;
import jakarta.mail.internet.MimeMessage;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class SmtpMailerAdapterTest {

  static final SiteMailSettings SITES =
      new SiteMailSettings(
          new SiteMail("no-reply@localhost", URI.create("http://localhost:3001"), null),
          new SiteMail("no-reply@astro.test", URI.create("https://astro.test"), "Star Keeper"),
          new SiteMail("no-reply@find.test", URI.create("https://find.test"), "Find Anything"));

  @Test
  void sends_a_vietnamese_one_line_mail_with_the_link() throws Exception {
    JavaMailSender sender = mock(JavaMailSender.class);
    when(sender.createMimeMessage()).thenReturn(new JavaMailSenderImpl().createMimeMessage());
    var adapter = new SmtpMailerAdapter(sender, SITES);
    URI link = URI.create("http://localhost:3001/vi/dang-nhap/xac-nhan?token=abc");

    adapter.sendMagicLink(Site.TUVI, new Email("a@example.com"), link, "vi");

    ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
    verify(sender).send(sent.capture());
    MimeMessage message = sent.getValue();
    assertThat(message.getSubject()).isEqualTo("Đăng nhập xem tử vi");
    assertThat(message.getAllRecipients()[0].toString()).isEqualTo("a@example.com");
    assertThat(message.getFrom()[0].toString()).isEqualTo("no-reply@localhost");
    String body = (String) message.getContent();
    assertThat(body)
        .contains(link.toString())
        .contains("liên kết dùng một lần, hết hạn sau 15 phút");
  }

  @Test
  void send_failure_is_redacted_and_carries_no_address_or_cause() {
    JavaMailSender sender = mock(JavaMailSender.class);
    when(sender.createMimeMessage()).thenReturn(new JavaMailSenderImpl().createMimeMessage());
    doThrow(new MailSendException("Invalid addresses: a@example.com"))
        .when(sender)
        .send(any(MimeMessage.class));
    var adapter = new SmtpMailerAdapter(sender, SITES);
    Logger logger = (Logger) LoggerFactory.getLogger(SmtpMailerAdapter.class);
    ListAppender<ILoggingEvent> logs = new ListAppender<>();
    logs.start();
    logger.addAppender(logs);
    try {
      assertThatThrownBy(
              () ->
                  adapter.sendMagicLink(
                      Site.TUVI,
                      new Email("a@example.com"),
                      URI.create("http://localhost/x?token=secret"),
                      "vi"))
          .isInstanceOf(MailDeliveryException.class)
          .hasNoCause()
          .hasMessageNotContaining("example.com");
      for (ILoggingEvent e : logs.list) {
        assertThat(e.getFormattedMessage() + e.getThrowableProxy())
            .doesNotContain("example.com", "secret");
      }
    } finally {
      logger.detachAppender(logs);
    }
  }

  @Test
  void an_astro_mail_goes_out_from_the_astro_sender_with_the_astro_text() throws Exception {
    JavaMailSender sender = mock(JavaMailSender.class);
    when(sender.createMimeMessage()).thenReturn(new JavaMailSenderImpl().createMimeMessage());
    var adapter = new SmtpMailerAdapter(sender, SITES);
    URI link = URI.create("https://astro.test/en/login/reset-password?token=abc");

    adapter.sendPasswordReset(Site.ASTRO, new Email("a@example.com"), link, "en");

    ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
    verify(sender).send(sent.capture());
    MimeMessage message = sent.getValue();
    assertThat(message.getFrom()[0].toString()).isEqualTo("no-reply@astro.test");
    assertThat(message.getSubject()).isEqualTo("Reset your password - Star Keeper");
    assertThat((String) message.getContent())
        .isEqualTo(
            "Open this link to reset your Star Keeper password: "
                + link
                + "\n\nThe link works once and expires in 30 minutes. If you did not ask for it,"
                + " ignore this mail: your old password still works.\n");
  }

  @Test
  void the_tuvi_verification_and_reset_mails_keep_their_sender_and_subjects() throws Exception {
    JavaMailSender sender = mock(JavaMailSender.class);
    when(sender.createMimeMessage())
        .thenReturn(new JavaMailSenderImpl().createMimeMessage())
        .thenReturn(new JavaMailSenderImpl().createMimeMessage());
    var adapter = new SmtpMailerAdapter(sender, SITES);
    URI link = URI.create("http://localhost:3001/vi/tai-khoan/xac-minh-email?token=abc");

    adapter.sendEmailVerification(Site.TUVI, new Email("a@example.com"), link, "en");
    adapter.sendPasswordReset(Site.TUVI, new Email("a@example.com"), link, "vi");

    ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
    verify(sender, org.mockito.Mockito.times(2)).send(sent.capture());
    assertThat(sent.getAllValues().get(0).getSubject()).isEqualTo("Xác minh email - xem tử vi");
    assertThat(sent.getAllValues().get(1).getSubject()).isEqualTo("Đặt lại mật khẩu - xem tử vi");
    assertThat(sent.getAllValues().get(0).getFrom()[0].toString()).isEqualTo("no-reply@localhost");
  }
}
