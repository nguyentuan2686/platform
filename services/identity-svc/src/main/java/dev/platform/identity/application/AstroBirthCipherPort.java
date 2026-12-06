package dev.platform.identity.application;

import dev.platform.identity.domain.AstroBirth;
import java.util.UUID;

/** Seals the astrology birth data, bound to the profile id and product. */
public interface AstroBirthCipherPort {

  int currentKeyId();

  byte[] encryptAstro(UUID profileId, AstroBirth birth);

  AstroBirth decryptAstro(UUID profileId, byte[] sealed);
}
