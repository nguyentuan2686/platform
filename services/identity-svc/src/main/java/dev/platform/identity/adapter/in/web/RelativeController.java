package dev.platform.identity.adapter.in.web;

import dev.platform.identity.application.ProfileNotFoundException;
import dev.platform.identity.application.RelativeUseCase;
import dev.platform.identity.application.SessionUseCase;
import dev.platform.identity.domain.Site;
import dev.platform.identity.domain.Subject;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** The relatives of a tử vi account; a guest or another site gets 404, like an unknown id. */
@RestController
public class RelativeController {

  private final RelativeUseCase relatives;
  private final SessionUseCase sessions;

  public RelativeController(RelativeUseCase relatives, SessionUseCase sessions) {
    this.relatives = relatives;
    this.sessions = sessions;
  }

  @GetMapping("/me/relatives")
  List<RelativeResponse> list(
      @RequestHeader(value = "Authorization", required = false) String authorization, Site site) {
    return relatives.list(account(authorization, site)).stream().map(RelativeResponse::of).toList();
  }

  @PostMapping("/me/relatives")
  ResponseEntity<RelativeResponse> create(
      @Valid @RequestBody RelativeRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    UUID account = account(authorization, site);
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(RelativeResponse.of(relatives.create(account, request.toCommand())));
  }

  @GetMapping("/me/relatives/{id}")
  RelativeResponse get(
      @PathVariable UUID id,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    return RelativeResponse.of(relatives.get(account(authorization, site), id));
  }

  @PutMapping("/me/relatives/{id}")
  RelativeResponse put(
      @PathVariable UUID id,
      @Valid @RequestBody RelativeRequest request,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    UUID account = account(authorization, site);
    return RelativeResponse.of(relatives.update(account, id, request.toCommand()));
  }

  @DeleteMapping("/me/relatives/{id}")
  ResponseEntity<Void> delete(
      @PathVariable UUID id,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      Site site) {
    relatives.delete(account(authorization, site), id);
    return ResponseEntity.noContent().build();
  }

  /** 401 without a session; 404 for a guest or a site other than tử vi. */
  private UUID account(String authorization, Site site) {
    if (site != Site.TUVI) {
      throw new ProfileNotFoundException();
    }
    if (!(sessions.resolve(Bearer.require(authorization), site) instanceof Subject.Account a)) {
      throw new ProfileNotFoundException();
    }
    return a.id();
  }
}
