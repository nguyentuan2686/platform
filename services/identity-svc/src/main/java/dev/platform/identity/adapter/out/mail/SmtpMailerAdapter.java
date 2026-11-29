package dev.platform.identity.adapter.out.mail;

import dev.platform.identity.application.MailDeliveryException;
import dev.platform.identity.application.MailerPort;
import dev.platform.identity.domain.Email;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/** Sends account mails as plain-text Vietnamese. Never logs the address or the link. */
public class SmtpMailerAdapter implements MailerPort {

  private static final Logger log = LoggerFactory.getLogger(SmtpMailerAdapter.class);

  static final String SUBJECT = "Đăng nhập xem tử vi";
  static final String VERIFY_SUBJECT = "Xác minh email - xem tử vi";
  static final String RESET_SUBJECT = "Đặt lại mật khẩu - xem tử vi";

  private final JavaMailSender sender;
  private final String from;

  public SmtpMailerAdapter(JavaMailSender sender, String from) {
    this.sender = sender;
    this.from = from;
  }

  @Override
  public void sendMagicLink(Email to, URI link, String lang) {
    send(
        to,
        SUBJECT,
        "Nhấn vào liên kết để đăng nhập: "
            + link
            + "\n\nLưu ý: liên kết dùng một lần, hết hạn sau 15 phút.\n",
        "magic link");
  }

  @Override
  public void sendEmailVerification(Email to, URI link, String lang) {
    send(
        to,
        VERIFY_SUBJECT,
        "Nhấn vào liên kết để xác minh email cho tài khoản xem tử vi: "
            + link
            + "\n\nLiên kết dùng một lần, hết hạn sau 24 giờ. Nếu con không tạo tài khoản,"
            + " hãy bỏ qua thư này.\n",
        "verification");
  }

  @Override
  public void sendPasswordReset(Email to, URI link, String lang) {
    send(
        to,
        RESET_SUBJECT,
        "Nhấn vào liên kết để đặt lại mật khẩu: "
            + link
            + "\n\nLiên kết dùng một lần, hết hạn sau 30 phút. Nếu con không yêu cầu,"
            + " hãy bỏ qua thư này: mật khẩu cũ vẫn giữ nguyên.\n",
        "password reset");
  }

  private void send(Email to, String subject, String body, String kind) {
    try {
      MimeMessage message = sender.createMimeMessage();
      MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
      helper.setFrom(from);
      helper.setTo(to.value());
      helper.setSubject(subject);
      helper.setText(body, false);
      sender.send(message);
    } catch (MessagingException | MailException e) {
      // The exception message embeds the address, so neither it nor the cause is kept.
      log.warn("{} mail failed: {}", kind, e.getClass().getSimpleName());
      throw new MailDeliveryException();
    }
    log.info("{} mail sent", kind);
  }
}
