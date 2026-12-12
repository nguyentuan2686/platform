package dev.platform.identity.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.platform.identity.application.GuestUseCase;
import dev.platform.identity.application.IssuedSession;
import dev.platform.identity.application.MagicLinkUseCase;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.SessionToken;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import dev.platform.starter.web.PlatformWebAutoConfiguration;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The site of a request comes from {@code X-Site} only: missing or empty is tử vi. */
@WebMvcTest({AuthController.class, MeController.class})
@Import({PlatformWebAutoConfiguration.class, IdentityExceptionHandler.class})
class SiteResolverTest {

  @Autowired MockMvc mvc;
  @MockitoBean GuestUseCase guests;
  @MockitoBean MagicLinkUseCase magicLinks;
  @MockitoBean SessionUseCase sessions;

  @Test
  void no_header_is_tuvi() throws Exception {
    when(sessions.resolve("t", Site.TUVI)).thenReturn(new Subject.Guest(UUID.randomUUID()));

    mvc.perform(get("/me").header("Authorization", "Bearer t")).andExpect(status().isOk());

    verify(sessions).resolve("t", Site.TUVI);
  }

  @Test
  void an_empty_header_is_tuvi() throws Exception {
    when(sessions.resolve("t", Site.TUVI)).thenReturn(new Subject.Guest(UUID.randomUUID()));

    mvc.perform(get("/me").header("Authorization", "Bearer t").header("X-Site", ""))
        .andExpect(status().isOk());

    verify(sessions).resolve("t", Site.TUVI);
  }

  @Test
  void astro_header_is_astro() throws Exception {
    when(sessions.resolve("t", Site.ASTRO)).thenReturn(new Subject.Guest(UUID.randomUUID()));

    mvc.perform(get("/me").header("Authorization", "Bearer t").header("X-Site", "astro"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kind").value("guest"));

    verify(sessions).resolve("t", Site.ASTRO);
  }

  @Test
  void an_unknown_site_is_a_400_problem_on_the_header() throws Exception {
    mvc.perform(get("/me").header("Authorization", "Bearer t").header("X-Site", "moon"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.type").value("urn:problem:validation-error"))
        .andExpect(jsonPath("$.errors[0].field").value("X-Site"))
        .andExpect(jsonPath("$.errors[0].message").value("must be tuvi, astro or find"))
        .andExpect(jsonPath("$.trace_id").exists());

    verify(sessions, never()).resolve(any(), any());
  }

  @Test
  void a_key_in_another_case_is_refused() throws Exception {
    mvc.perform(post("/guests").header("X-Site", "ASTRO"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("X-Site"));

    verify(guests, never()).create(any());
  }

  @Test
  void a_guest_is_created_on_the_request_site() throws Exception {
    UUID id = UUID.randomUUID();
    when(guests.create(Site.ASTRO))
        .thenReturn(
            new IssuedSession(
                SessionToken.generate(new SecureRandom()),
                new Subject.Guest(id),
                Instant.parse("2026-12-25T00:00:00Z")));

    mvc.perform(post("/guests").header("X-Site", "astro"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.guest_id").value(id.toString()));
  }
}
