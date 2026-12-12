package dev.platform.findsvc.domain.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.util.List;
import org.junit.jupiter.api.Test;

class VietnameseTextTest {

  @Test
  void case_accents_and_unicode_form_do_not_matter() {
    var nfd = Normalizer.normalize("Vĩnh Phúc", Normalizer.Form.NFD);

    assertThat(VietnameseText.normalize("Vĩnh Phúc")).isEqualTo("vinh phuc");
    assertThat(VietnameseText.normalize("VĨNH PHÚC")).isEqualTo("vinh phuc");
    assertThat(VietnameseText.normalize(nfd)).isEqualTo("vinh phuc");
  }

  @Test
  void d_with_stroke_becomes_d() {
    assertThat(VietnameseText.normalize("Đường Láng")).isEqualTo("duong lang");
    assertThat(VietnameseText.normalize("đ")).isEqualTo("d");
  }

  @Test
  void punctuation_collapses_to_single_spaces_and_trims() {
    assertThat(VietnameseText.normalize("  TP.HCM -- Bà Rịa–Vũng Tàu! "))
        .isEqualTo("tp hcm ba ria vung tau");
  }

  @Test
  void null_and_blank_are_empty() {
    assertThat(VietnameseText.normalize(null)).isEmpty();
    assertThat(VietnameseText.normalize("  ...  ")).isEmpty();
    assertThat(VietnameseText.tokens(null)).isEmpty();
  }

  @Test
  void tokens_split_the_normalized_text() {
    assertThat(VietnameseText.tokens("Sài Gòn, 2025")).isEqualTo(List.of("sai", "gon", "2025"));
  }
}
