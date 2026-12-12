package dev.platform.findsvc.adapter.in.web;

import dev.platform.findsvc.application.ProfileService;
import dev.platform.findsvc.domain.Viewer;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProfileController {

  private final ProfileService profiles;

  public ProfileController(ProfileService profiles) {
    this.profiles = profiles;
  }

  @GetMapping("/find/me/profile")
  ProfileResponse get(Viewer viewer) {
    return profiles
        .get(viewer.accountId())
        .map(p -> ProfileResponse.of(p, profiles.today()))
        .orElseThrow(() -> new FindProblem(HttpStatus.NOT_FOUND, "profile_missing"));
  }

  @PutMapping("/find/me/profile")
  ProfileResponse put(Viewer viewer, @Valid @RequestBody ProfileRequest body) {
    var saved = profiles.put(viewer.accountId(), body.gender(), body.birthYear(), body.consent());
    return ProfileResponse.of(saved, profiles.today());
  }
}
