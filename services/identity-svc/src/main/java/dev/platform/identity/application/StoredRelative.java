package dev.platform.identity.application;

import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.Relation;
import java.util.UUID;

/** A relative as persisted: the birth data only as ciphertext. {@code toString} is redacted. */
public record StoredRelative(
    UUID id,
    Relation relation,
    String label,
    byte[] birthEnc,
    int keyId,
    Calendar calendar,
    boolean locked) {

  @Override
  public String toString() {
    return "StoredRelative[redacted]";
  }
}
