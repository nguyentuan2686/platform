package dev.platform.findsvc.domain.post;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.findsvc.adapter.out.crypto.HmacDocHasher;
import org.junit.jupiter.api.Test;

class DocSecretTest {

  private final HmacDocHasher hasher = new HmacDocHasher("test-pepper");

  @Test
  void number_keeps_only_digits_and_upper_case_letters() {
    assertThat(DocSecret.normalizeNumber("001 092-001.234")).isEqualTo("001092001234");
    assertThat(DocSecret.normalizeNumber("b12-345 678")).isEqualTo("B12345678");
    assertThat(DocSecret.normalizeNumber(null)).isEmpty();
  }

  @Test
  void the_same_number_written_differently_hashes_equal() {
    var a = hasher.hash("doc.national_id", new DocSecret("001 092-001.234", null));
    var b = hasher.hash("doc.national_id", new DocSecret("001092001234", null));

    assertThat(a.number()).hasSize(32).isEqualTo(b.number());
    assertThat(a.holderName()).isNull();
  }

  @Test
  void a_different_category_or_pepper_hashes_differently() {
    var id = hasher.hash("doc.national_id", new DocSecret("001092001234", null));
    var passport = hasher.hash("doc.passport", new DocSecret("001092001234", null));
    var otherPepper =
        new HmacDocHasher("other").hash("doc.national_id", new DocSecret("001092001234", null));

    assertThat(passport.number()).isNotEqualTo(id.number());
    assertThat(otherPepper.number()).isNotEqualTo(id.number());
  }

  @Test
  void holder_names_hash_without_accents_or_case() {
    var a = hasher.hash("doc.national_id", new DocSecret("1", "Nguyễn Văn  A"));
    var b = hasher.hash("doc.national_id", new DocSecret("1", "NGUYEN VAN A"));

    assertThat(a.holderName()).hasSize(32).isEqualTo(b.holderName());
    assertThat(a.holderName()).isNotEqualTo(a.number());
  }

  @Test
  void to_string_hides_the_plaintext() {
    assertThat(new DocSecret("001092001234", "Nguyễn Văn A").toString())
        .doesNotContain("001092001234")
        .doesNotContain("Nguy");
  }
}
