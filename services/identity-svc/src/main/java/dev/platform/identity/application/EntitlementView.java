package dev.platform.identity.application;

import dev.platform.identity.domain.PassKind;
import java.time.Instant;
import java.util.List;

/**
 * {@code pass} is null without an active pass; {@code questionsLeft} null means unlimited. {@code
 * admin}: questions are not charged (server config only; a hidden daily cap still applies).
 */
public record EntitlementView(int credits, PassView pass, List<String> features, boolean admin) {

  public EntitlementView(int credits, PassView pass, List<String> features) {
    this(credits, pass, features, false);
  }

  public record PassView(PassKind kind, Instant endsAt, Integer questionsLeft) {}
}
