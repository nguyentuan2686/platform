package dev.platform.reading.tuvi.domain.verdict;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class Score10Test {

  /** 5 is bình's middle; the level bands of the point table map onto the 0–10 scale. */
  @ParameterizedTest
  @CsvSource({
    "0, 5", "1, 6", "-1, 4", "2, 7", "3, 8", "4, 9", "5, 10", "9, 10", "-2, 3", "-3, 2", "-4, 1",
    "-5, 0", "-9, 0"
  })
  void a_raw_point_total_maps_onto_zero_to_ten(int raw, int ten) {
    assertThat(Score10.of(raw)).isEqualTo(ten);
  }
}
