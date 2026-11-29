package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TimingIntentTest {

  static final int NOW = 2026;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Khi nào tôi gặp được người hợp?",
        "Bao giờ tôi lấy vợ?",
        "Năm nào tôi cưới?",
        "Lúc nào tôi đổi việc được",
        "Tôi lấy chồng năm mấy",
        "Tháng nào tôi có tiền",
        "Tháng mấy thì tôi thăng chức",
        "Bao lâu nữa tôi mua được nhà",
        "Mấy tuổi tôi lập gia đình",
        "Tuổi nào thì tôi có con",
        "Thời điểm nào hợp để khởi nghiệp",
        "Sắp tới tình duyên thế nào",
        "khi nao toi gap duoc nguoi hop",
        "bao gio toi lay vo",
        "BAO GIỜ tôi lấy vợ"
      })
  void timing_words_are_detected(String q) {
    assertThat(TimingIntent.detect(q, NOW).timing()).as(q).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Tình duyên của tôi ra sao",
        "Cung Mệnh của tôi thuộc hành gì",
        "Năm tôi ba mươi tuổi có gì đặc biệt"
      })
  void ordinary_questions_have_no_timing(String q) {
    TimingIntent t = TimingIntent.detect(q, NOW);
    assertThat(t.timing()).as(q).isFalse();
    assertThat(t.targetYears()).as(q).isEmpty();
  }

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          Năm 2027 công việc thế nào?        | 2027
          Tình duyên năm 2041 ra sao         | 2041
          Năm 2026 tôi có đổi việc không     | 2026
          Năm nay tài lộc thế nào            | 2026
          Năm sau tôi có lấy vợ không        | 2027
          Năm tới sự nghiệp ra sao           | 2027
          Sang năm tôi có nên chuyển nhà     | 2027
          nam sau tinh duyen the nao         | 2027
          nam nay cong viec ra sao           | 2026
          Năm 2025 và năm 2028 khác gì       | 2028
          """)
  void target_year_is_detected(String q, int year) {
    assertThat(TimingIntent.detect(q, NOW).targetYears()).as(q).containsExactly(year);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Năm 2020 tôi đã đổi việc, có đúng không",
        "Năm 2042 tôi ra sao",
        "Số 12345 có ý nghĩa gì",
        "Năm tôi lấy vợ có gì đặc biệt",
        "Năm sáu tuổi tôi thế nào"
      })
  void years_out_of_range_or_lookalikes_are_ignored(String q) {
    assertThat(TimingIntent.detect(q, NOW).targetYears()).as(q).isEmpty();
  }

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          Năm nay và năm sau đường tình duyên của tôi thế nào | 2026 2027
          nam nay va nam sau tinh duyen the nao               | 2026 2027
          Năm nay hay năm sau tốt hơn                         | 2026 2027
          2 năm tới công việc của tôi ra sao                  | 2026 2027
          hai năm tới tài lộc thế nào                         | 2026 2027
          3 năm tới tôi có lấy vợ không                       | 2026 2027 2028
          ba năm sắp tới sự nghiệp ra sao                     | 2026 2027 2028
          5 năm tới tôi có mua được nhà không                 | 2026 2027 2028
          Năm 2027 và năm 2028 khác gì nhau                   | 2027 2028
          Từ 2027 đến 2029 tình duyên thế nào                 | 2027 2028 2029
          2027-2030 tôi có nên khởi nghiệp không              | 2027 2028 2029
          Năm 2028, năm nay và năm sau                        | 2026 2027 2028
          năm 2029 và năm 2027 thì sao                        | 2027 2029
          """)
  void several_target_years_are_detected_in_order_at_most_three(String q, String years) {
    List<Integer> expected =
        java.util.Arrays.stream(years.trim().split(" ")).map(Integer::valueOf).toList();
    assertThat(TimingIntent.detect(q, NOW).targetYears()).as(q).isEqualTo(expected);
  }

  @Test
  void a_count_of_years_never_reads_as_next_year_alone() {
    // "năm tới" inside "2 năm tới" is part of the range, not "next year"
    assertThat(TimingIntent.detect("2 năm tới thế nào", NOW).targetYears())
        .containsExactly(2026, 2027);
    assertThat(TimingIntent.detect("năm tới thế nào", NOW).targetYears()).containsExactly(2027);
  }

  @Test
  void none_and_null() {
    assertThat(TimingIntent.NONE.timing()).isFalse();
    assertThat(TimingIntent.NONE.targetYears()).isEmpty();
    assertThat(new TimingIntent(true, null).targetYears()).isEqualTo(List.of());
    assertThat(TimingIntent.detect(null, NOW)).isEqualTo(TimingIntent.NONE);
  }
}
