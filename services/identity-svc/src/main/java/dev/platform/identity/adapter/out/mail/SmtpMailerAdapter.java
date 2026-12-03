package dev.platform.identity.adapter.out.mail;

import dev.platform.identity.application.MailDeliveryException;
import dev.platform.identity.application.MailerPort;
import dev.platform.identity.application.SiteMailSettings;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.SiteMail;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * Sends account mails as plain text, from the site's sender with the site's texts ({@link
 * MailTemplates}). Never logs the address or the link.
 */
public class SmtpMailerAdapter implements MailerPort {

  private static final Logger log = LoggerFactory.getLogger(SmtpMailerAdapter.class);

  private final JavaMailSender sender;
  private final SiteMailSettings sites;

  public SmtpMailerAdapter(JavaMailSender sender, SiteMailSettings sites) {
    this.sender = sender;
    this.sites = sites;
  }

  @Override
  public void sendMagicLink(Site site, Email to, URI link, String lang) {
    send(site, to, SiteMail.Kind.MAGIC_LINK, link, lang, "magic link");
  }

  @Override
  public void sendEmailVerification(Site site, Email to, URI link, String lang) {
    send(site, to, SiteMail.Kind.VERIFY_EMAIL, link, lang, "verification");
  }

  @Override
  public void sendPasswordReset(Site site, Email to, URI link, String lang) {
    send(site, to, SiteMail.Kind.PASSWORD_RESET, link, lang, "password reset");
  }

  private void send(Site site, Email to, SiteMail.Kind kind, URI link, String lang, String label) {
    SiteMail settings = sites.of(site);
    MailTemplates.Mail mail = MailTemplates.render(site, kind, lang, settings.brand(), link);
    try {
      MimeMessage message = sender.createMimeMessage();
      MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
      helper.setFrom(settings.from());
      helper.setTo(to.value());
      helper.setSubject(mail.subject());
      helper.setText(mail.body(), false);
      sender.send(message);
    } catch (MessagingException | MailException e) {
      // The exception message embeds the address, so neither it nor the cause is kept.
      log.warn("{} mail failed (site {}): {}", label, site.key(), e.getClass().getSimpleName());
      throw new MailDeliveryException();
    }
    log.info("{} mail sent (site {})", label, site.key());
  }
}
