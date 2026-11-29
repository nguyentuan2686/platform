package dev.platform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DisplayNameTest {

  @Test
  void a_provider_name_is_cleaned_and_cut() {
    assertThat(DisplayName.fromProvider("  Nguyễn \t Văn\nAn ")).contains("Nguyễn Văn An");
    assertThat(DisplayName.fromProvider("ữ".repeat(80)).orElseThrow()).hasSize(60);
    assertThat(DisplayName.fromProvider("   ")).isEmpty();
    assertThat(DisplayName.fromProvider(null)).isEmpty();
  }

  @Test
  void a_typed_name_is_cleaned_blank_clears_and_bad_input_is_refused() {
    assertThat(DisplayName.typed("  Trần   Thị B ")).contains("Trần Thị B");
    assertThat(DisplayName.typed("  ")).isEmpty();
    assertThat(DisplayName.typed(null)).isEmpty();
    assertThatThrownBy(() -> DisplayName.typed("a".repeat(61)))
        .isInstanceOf(CredentialValidationException.class);
    assertThatThrownBy(() -> DisplayName.typed("a\u0000b"))
        .isInstanceOf(CredentialValidationException.class)
        .extracting(e -> ((CredentialValidationException) e).field())
        .isEqualTo("display_name");
  }
}
