package dev.platform.findsvc.application.port;

import dev.platform.findsvc.domain.post.DocSecret;

/** Turns a document number (and holder name) into keyed hashes; the only consumer of plaintext. */
public interface DocHasher {

  /**
   * HMAC-SHA256 of {@code category + ":" + normalizeNumber(number)} and, when a holder name is
   * given, of {@code "name:" + VietnameseText.normalize(name)}.
   */
  DocSecret.DocHashes hash(String category, DocSecret secret);
}
