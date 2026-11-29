package dev.platform.identity.application;

import dev.platform.identity.domain.Email;
import java.net.URI;

/**
 * Account mails. Each throws {@link MailDeliveryException} when the relay refuses or fails. The
 * verification and reset mails default to "not sent", so a mailer that only knows magic links (test
 * doubles) degrades like a missing relay.
 */
public interface MailerPort {

  void sendMagicLink(Email to, URI link, String lang);

  default void sendEmailVerification(Email to, URI link, String lang) {
    throw new MailDeliveryException();
  }

  default void sendPasswordReset(Email to, URI link, String lang) {
    throw new MailDeliveryException();
  }
}
