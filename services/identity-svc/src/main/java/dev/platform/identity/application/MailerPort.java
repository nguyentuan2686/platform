package dev.platform.identity.application;

import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import java.net.URI;

/**
 * Account mails, each sent as the given site (its sender, texts and brand). Each throws {@link
 * MailDeliveryException} when the relay refuses or fails. The verification and reset mails default
 * to "not sent", so a mailer that only knows magic links (test doubles) degrades like a missing
 * relay.
 */
public interface MailerPort {

  void sendMagicLink(Site site, Email to, URI link, String lang);

  default void sendEmailVerification(Site site, Email to, URI link, String lang) {
    throw new MailDeliveryException();
  }

  default void sendPasswordReset(Site site, Email to, URI link, String lang) {
    throw new MailDeliveryException();
  }
}
