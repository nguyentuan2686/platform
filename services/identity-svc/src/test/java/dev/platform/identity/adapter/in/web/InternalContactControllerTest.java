package dev.platform.identity.adapter.in.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.platform.identity.application.AccountContactUseCase;
import dev.platform.identity.application.AccountNotFoundException;
import dev.platform.identity.domain.Email;
import dev.platform.identity.domain.Site;
import dev.platform.starter.web.PlatformWebAutoConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The internal contact lookup: internal token only, scoped to the request site. */
@WebMvcTest(
    value = InternalContactController.class,
    properties = "platform.internal-token=test-internal-token")
@Import({PlatformWebAutoConfiguration.class, IdentityExceptionHandler.class})
class InternalContactControllerTest {

  static final String TOKEN = "test-internal-token";

  @Autowired MockMvc mvc;
  @MockitoBean AccountContactUseCase contacts;

  @Test
  void a_verified_email_of_the_request_site_is_returned() throws Exception {
    UUID id = UUID.randomUUID();
    when(contacts.verifiedEmail(id, Site.FIND)).thenReturn(new Email("a@example.test"));

    mvc.perform(
            get("/internal/accounts/{id}/contact", id)
                .header("X-Internal-Token", TOKEN)
                .header("X-Site", "find"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("a@example.test"));
  }

  @Test
  void an_unverified_or_other_site_account_is_a_404() throws Exception {
    UUID id = UUID.randomUUID();
    when(contacts.verifiedEmail(id, Site.FIND)).thenThrow(new AccountNotFoundException());

    mvc.perform(
            get("/internal/accounts/{id}/contact", id)
                .header("X-Internal-Token", TOKEN)
                .header("X-Site", "find"))
        .andExpect(status().isNotFound());
  }

  @Test
  void without_the_internal_token_it_is_a_401() throws Exception {
    mvc.perform(get("/internal/accounts/{id}/contact", UUID.randomUUID()).header("X-Site", "find"))
        .andExpect(status().isUnauthorized());
  }
}
