package dev.platform.reading.tuvi.domain.verdict;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TrendTest {

  @ParameterizedTest
  @CsvSource({
    "5 5 5, FLAT",
    "5, FLAT",
    "5 7 8, RISING",
    "5 5 7, RISING",
    "5 7 7, RISING",
    "8 7 5, FALLING",
    "7 7 5, FALLING",
    "7 4 6, DIP",
    "5 3 5, DIP",
    "5 8 6, PEAK",
    "3 5 4, PEAK"
  })
  void the_shape_of_the_scores_names_the_trend(String scores, Trend trend) {
    List<Integer> s = Arrays.stream(scores.split(" ")).map(Integer::valueOf).toList();

    assertThat(Trend.of(s)).isEqualTo(trend);
  }
}
