package dev.platform.findsvc.adapter.out.crypto;

import dev.platform.findsvc.application.port.DocHasher;
import dev.platform.findsvc.domain.post.DocSecret;
import dev.platform.findsvc.domain.text.VietnameseText;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** {@link DocHasher} keyed with FIND_DOC_PEPPER. */
public class HmacDocHasher implements DocHasher {

  private static final String ALGORITHM = "HmacSHA256";

  private final SecretKeySpec key;

  public HmacDocHasher(String pepper) {
    if (pepper == null || pepper.isBlank()) {
      throw new IllegalArgumentException("pepper must not be blank");
    }
    this.key = new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), ALGORITHM);
  }

  @Override
  public DocSecret.DocHashes hash(String category, DocSecret secret) {
    var number = hmac(category + ":" + DocSecret.normalizeNumber(secret.number()));
    var name = VietnameseText.normalize(secret.holderName());
    return new DocSecret.DocHashes(number, name.isEmpty() ? null : hmac("name:" + name));
  }

  private byte[] hmac(String input) {
    try {
      var mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      return mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
    } catch (GeneralSecurityException e) {
      // HmacSHA256 is mandatory in every JRE; never include the input in the message.
      throw new IllegalStateException("HMAC-SHA256 unavailable", e);
    }
  }

  @Override
  public String toString() {
    return "HmacDocHasher[key hidden]";
  }
}
