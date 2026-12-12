package dev.platform.identity.adapter.in.web;

import dev.platform.identity.application.AccountContactUseCase;
import dev.platform.identity.domain.Site;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service contact lookup (guarded by {@code X-Internal-Token}, no bearer). */
@RestController
public class InternalContactController {

  private final AccountContactUseCase contacts;

  public InternalContactController(AccountContactUseCase contacts) {
    this.contacts = contacts;
  }

  public record ContactResponse(String email) {

    @Override
    public String toString() {
      return "ContactResponse[redacted]";
    }
  }

  @GetMapping("/internal/accounts/{id}/contact")
  ContactResponse contact(@PathVariable("id") UUID id, Site site) {
    return new ContactResponse(contacts.verifiedEmail(id, site).value());
  }
}
