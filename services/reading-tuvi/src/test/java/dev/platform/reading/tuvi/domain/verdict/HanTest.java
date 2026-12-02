package dev.platform.reading.tuvi.domain.verdict;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HanTest {

  /** bình or better says no hạn; trắc trở is nhẹ (3) or trung bình (2); nhiều trắc trở nặng. */
  @ParameterizedTest
  @CsvSource({"10,", "7,", "5,", "4,", "3, NHE", "2, TRUNG_BINH", "1, NANG", "0, NANG"})
  void a_stage_score_maps_onto_its_han(int score10, Han expected) {
    assertThat(Han.of(score10)).isEqualTo(Optional.ofNullable(expected));
  }

  @ParameterizedTest
  @CsvSource({
    "NHE, có thể gặp hạn nhẹ, hạn nhẹ",
    "TRUNG_BINH, có thể gặp hạn trung bình, hạn trung bình",
    "NANG, có thể gặp hạn khá nặng, hạn khá nặng"
  })
  void each_han_is_said_as_a_possibility_with_its_weight(Han han, String phrase, String core) {
    assertThat(han.phraseVi()).isEqualTo(phrase);
    assertThat(han.mustSayVi()).isEqualTo(core);
  }
}
