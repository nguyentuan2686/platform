package dev.platform.findsvc.domain.post;

import java.time.LocalDate;

/**
 * A post as submitted for create or replace. {@code doc} carries a document number in plaintext on
 * its way to the hasher; it is never stored and {@link #toString()} hides it.
 */
public record PostDraft(
    PostDomain domain,
    Side side,
    String title,
    String description,
    Location location,
    LocalDate eventDate,
    LocalDate dateFrom,
    LocalDate dateTo,
    Attributes attributes,
    DocSecret doc) {

  @Override
  public String toString() {
    return "PostDraft[domain="
        + domain
        + ", side="
        + side
        + ", doc="
        + (doc == null ? "none" : "[hidden]")
        + "]";
  }
}
