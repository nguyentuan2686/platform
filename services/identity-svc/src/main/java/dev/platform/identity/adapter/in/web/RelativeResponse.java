package dev.platform.identity.adapter.in.web;

import dev.platform.identity.application.RelativeView;
import dev.platform.identity.domain.Calendar;
import java.util.UUID;

/** A relative as returned by {@code /me/relatives}; {@code birth} has the /me/profile shape. */
public record RelativeResponse(
    UUID id,
    String relation,
    String label,
    ProfileResponse.BirthResponse birth,
    Calendar calendar,
    boolean locked) {

  static RelativeResponse of(RelativeView view) {
    return new RelativeResponse(
        view.id(),
        view.relation().wire(),
        view.label(),
        new ProfileResponse.BirthResponse(
            view.birth().birth(), view.birth().zone(), view.birth().gender()),
        view.calendar(),
        view.locked());
  }

  @Override
  public String toString() {
    return "RelativeResponse[redacted]";
  }
}
