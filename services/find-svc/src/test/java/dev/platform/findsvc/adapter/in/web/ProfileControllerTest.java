package dev.platform.findsvc.adapter.in.web;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.platform.findsvc.application.ProfileService;
import dev.platform.findsvc.application.port.AccountRequired;
import dev.platform.findsvc.application.port.IdentityPort;
import dev.platform.findsvc.application.port.IdentityUnavailable;
import dev.platform.findsvc.application.port.ProfileRepository;
import dev.platform.findsvc.domain.Viewer;
import dev.platform.findsvc.domain.profile.FindProfile;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProfileController.class)
// Fully qualified, not imported: see InfoControllerTest.
@Import({
  dev.platform.starter.web.PlatformWebAutoConfiguration.class,
  FindWebConfiguration.class,
  ProfileControllerTest.Fakes.class
})
class ProfileControllerTest {

  static final UUID ACCOUNT = UUID.randomUUID();

  @TestConfiguration
  static class Fakes {
    @Bean
    ProfileRepository repository() {
      var store = new ConcurrentHashMap<UUID, FindProfile>();
      return new ProfileRepository() {
        @Override
        public Optional<FindProfile> find(UUID accountId) {
          return Optional.ofNullable(store.get(accountId));
        }

        @Override
        public void save(FindProfile profile) {
          store.put(profile.accountId(), profile);
        }
      };
    }

    @Bean
    ProfileService profileService(ProfileRepository repository) {
      return new ProfileService(
          repository, Clock.fixed(Instant.parse("2026-12-12T03:00:00Z"), ZoneOffset.UTC));
    }
  }

  @Autowired MockMvc mvc;
  @MockitoBean IdentityPort identity;

  @BeforeEach
  void account() {
    when(identity.resolve("good")).thenReturn(Optional.of(new Viewer(ACCOUNT)));
  }

  @Test
  void no_bearer_is_401_unauthenticated() throws Exception {
    mvc.perform(get("/find/me/profile"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.reason").value("unauthenticated"))
        .andExpect(jsonPath("$.trace_id").exists());
  }

  @Test
  void unknown_token_is_401() throws Exception {
    when(identity.resolve("bad")).thenReturn(Optional.empty());

    mvc.perform(get("/find/me/profile").header("Authorization", "Bearer bad"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.reason").value("unauthenticated"));
  }

  @Test
  void guest_is_403_account_required() throws Exception {
    when(identity.resolve(anyString())).thenThrow(new AccountRequired());

    mvc.perform(get("/find/me/profile").header("Authorization", "Bearer guest"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.reason").value("account_required"));
  }

  @Test
  void identity_down_is_503() throws Exception {
    when(identity.resolve("down")).thenThrow(new IdentityUnavailable("boom", null));

    mvc.perform(get("/find/me/profile").header("Authorization", "Bearer down"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.reason").value("identity_unavailable"));
  }

  @Test
  void missing_profile_is_404_profile_missing() throws Exception {
    mvc.perform(get("/find/me/profile").header("Authorization", "Bearer good"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.reason").value("profile_missing"));
  }

  @Test
  void put_then_get_round_trips() throws Exception {
    mvc.perform(
            put("/find/me/profile")
                .header("Authorization", "Bearer good")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"gender\":\"FEMALE\",\"birth_year\":2000,\"consent\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.gender").value("FEMALE"))
        .andExpect(jsonPath("$.birth_year").value(2000));

    mvc.perform(get("/find/me/profile").header("Authorization", "Bearer good"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.gender").value("FEMALE"))
        .andExpect(jsonPath("$.birth_year").value(2000))
        .andExpect(jsonPath("$.age").value(26))
        .andExpect(jsonPath("$.consent_at").value("2026-12-12T03:00:00Z"));
  }

  @Test
  void consent_false_is_400() throws Exception {
    mvc.perform(
            put("/find/me/profile")
                .header("Authorization", "Bearer good")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"gender\":\"MALE\",\"birth_year\":2000,\"consent\":false}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.reason").value("consent_required"));
  }

  @Test
  void under_16_is_400_with_reason() throws Exception {
    mvc.perform(
            put("/find/me/profile")
                .header("Authorization", "Bearer good")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"gender\":\"MALE\",\"birth_year\":2020,\"consent\":true}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.reason").value("under_16"));
  }

  @Test
  void future_birth_year_is_400_invalid_birth_year() throws Exception {
    mvc.perform(
            put("/find/me/profile")
                .header("Authorization", "Bearer good")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"gender\":\"MALE\",\"birth_year\":2999,\"consent\":true}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.reason").value("invalid_birth_year"));
  }

  @Test
  void unknown_gender_or_missing_field_is_400() throws Exception {
    mvc.perform(
            put("/find/me/profile")
                .header("Authorization", "Bearer good")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"gender\":\"ROBOT\",\"birth_year\":2000,\"consent\":true}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put("/find/me/profile")
                .header("Authorization", "Bearer good")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"gender\":\"MALE\",\"consent\":true}"))
        .andExpect(status().isBadRequest());
  }
}
