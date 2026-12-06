package dev.platform.identity.adapter.in.web;

import dev.platform.identity.application.AstroProfileUseCase;
import dev.platform.identity.application.ProfileNotFoundException;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.AstroBirth;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AstroProfileController {

  private final AstroProfileUseCase profiles;
  private final SessionUseCase sessions;

  public AstroProfileController(AstroProfileUseCase profiles, SessionUseCase sessions) {
    this.profiles = profiles;
    this.sessions = sessions;
  }

  @GetMapping("/me/astro-profile")
  AstroProfileResponse get(
      @RequestHeader(value = "Authorization", required = false) String authorization, Site site) {
    return profiles
        .get(subject(authorization, site))
        .map(AstroProfileResponse::of)
        .orElseThrow(ProfileNotFoundException::new);
  }

  @PutMapping("/me/astro-profile")
  AstroProfileResponse put(
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestBody AstroProfileRequest request,
      Site site) {
    return AstroProfileResponse.of(
        profiles.put(
            subject(authorization, site),
            request.label(),
            request.birth() == null ? null : request.birth().toDomain(),
            request.houseSystem()));
  }

  @DeleteMapping("/me/astro-profile")
  ResponseEntity<Void> delete(
      @RequestHeader(value = "Authorization", required = false) String authorization, Site site) {
    profiles.delete(subject(authorization, site));
    return ResponseEntity.noContent().build();
  }

  private Subject subject(String authorization, Site site) {
    if (site != Site.ASTRO) {
      throw new ProfileNotFoundException();
    }
    return sessions.resolve(Bearer.require(authorization), site);
  }

  public record AstroProfileRequest(String label, BirthRequest birth, String houseSystem) {
    @Override
    public String toString() {
      return "AstroProfileRequest[redacted]";
    }
  }

  public record BirthRequest(
      String birth, String zone, Double lat, Double lon, String placeLabel, Boolean timeKnown) {
    AstroBirth toDomain() {
      return new AstroBirth(birth, zone, lat, lon, placeLabel, timeKnown);
    }

    @Override
    public String toString() {
      return "AstroBirthRequest[redacted]";
    }
  }

  public record AstroProfileResponse(
      UUID id, String label, AstroBirth birth, String houseSystem, boolean birthLocked) {
    static AstroProfileResponse of(AstroProfileUseCase.View view) {
      var profile = view.profile();
      return new AstroProfileResponse(
          profile.id(),
          profile.label(),
          profile.birth(),
          profile.houseSystem(),
          view.birthLocked());
    }

    @Override
    public String toString() {
      return "AstroProfileResponse[redacted]";
    }
  }
}
