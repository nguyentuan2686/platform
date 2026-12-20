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

  /** Owner 2026-11-29: "năm 26 với 27 tình duyên thế nào" got a generic answer. */
  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          năm 26 với 27 tình duyên thế nào          | 2026 2027
          nam 26 voi 27 tinh duyen the nao          | 2026 2027
          năm 26 tình duyên ra sao                  | 2026
          26 với 27 tình duyên thế nào              | 2026 2027
          năm 26 và 27 công việc ra sao             | 2026 2027
          năm 26 và năm 27 thì sao                  | 2026 2027
          tình duyên '27 thế nào                    | 2027
          năm 2026-27 tài lộc ra sao                | 2026 2027
          26-27 sự nghiệp thế nào                   | 2026 2027
          năm 27, 28 có nên cưới không              | 2027 2028
          năm 26 hay 27 thì tốt hơn                 | 2026 2027
          Năm 26 27 công danh có lên không?         | 2026 2027
          năm 2026 2027 thế nào                     | 2026 2027
          năm 2026 30 triệu có đủ không             | 2026
          """)
  void two_digit_years_are_read_as_20yy(String q, String years) {
    List<Integer> expected =
        java.util.Arrays.stream(years.trim().split(" ")).map(Integer::valueOf).toList();
    assertThat(TimingIntent.detect(q, NOW).targetYears()).as(q).isEqualTo(expected);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "năm 26 tuổi tôi có lấy vợ không",
        "tôi 26 tuổi, tình duyên thế nào",
        "26-27 tuổi có nên cưới không",
        "nhà số 26 có hợp không",
        "năm 50 tình duyên ra sao",
        "năm 25 tôi đã chia tay",
        "tôi có 2 người yêu, 26 với 27 tuổi"
      })
  void two_digit_numbers_that_are_not_years_are_ignored(String q) {
    assertThat(TimingIntent.detect(q, NOW).targetYears()).as(q).isEmpty();
  }

  @Test
  void a_count_of_years_never_reads_as_next_year_alone() {
    // "năm tới" inside "2 năm tới" is part of the range, not "next year"
    assertThat(TimingIntent.detect("2 năm tới thế nào", NOW).targetYears())
        .containsExactly(2026, 2027);
    assertThat(TimingIntent.detect("năm tới thế nào", NOW).targetYears()).containsExactly(2027);
  }

  /** Eval 2026-12-08 (fu07.2): "năm sau nữa" read as next year, so 2027 was asked again. */
  @Test
  void the_year_after_next_is_two_years_on() {
    assertThat(TimingIntent.detect("Năm sau nữa thì sao?", NOW).targetYears())
        .containsExactly(2028);
    assertThat(TimingIntent.detect("nam sau nua thi sao", NOW).targetYears()).containsExactly(2028);
    assertThat(TimingIntent.detect("năm tới nữa thế nào", NOW).targetYears()).containsExactly(2028);
    assertThat(TimingIntent.detect("năm sau và năm sau nữa", NOW).targetYears())
        .containsExactly(2027, 2028);
  }

  @Test
  void none_and_null() {
    assertThat(TimingIntent.NONE.timing()).isFalse();
    assertThat(TimingIntent.NONE.targetYears()).isEmpty();
    assertThat(new TimingIntent(true, null).targetYears()).isEqualTo(List.of());
    assertThat(TimingIntent.detect(null, NOW)).isEqualTo(TimingIntent.NONE);
  }

  // prod test 2026-12-11: "cưới ngày 26.1" was answered with no year; asked on 2026-12-11 it is
  // 2027
  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiter = '|',
      value = {
        "cưới ngày 26.1 hợp lý không | 2027",
        "cuoi ngay 26.1 co hop khong | 2027",
        "hôm 26-1 có nên khai trương | 2027",
        "cưới 26/1 được không | 2027",
        "ngày 20/12 xuất hành được không | 2026",
        "26 tháng 1 cưới được không | 2027",
        "ngày 11.12 có tốt không | 2026",
        "cưới 26.1.2027 được không | 2027"
      })
  void a_day_and_month_reads_as_their_next_occurrence(String q, int year) {
    TimingIntent t = TimingIntent.detect(q, java.time.LocalDate.of(2026, 12, 11));
    assertThat(t.targetYears()).containsExactly(year);
    assertThat(t.timing()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "có nên vay 1.5 tỷ không",
        "lãi 2.5 phần trăm",
        "ngày 32.1 có tốt không",
        "ngày 5.13"
      })
  void money_and_impossible_dates_name_no_year(String q) {
    assertThat(TimingIntent.detect(q, java.time.LocalDate.of(2026, 12, 11)).targetYears())
        .isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "bao năm sau tôi có hạn",
        "mấy năm tới sức khỏe thế nào",
        "nhung nam toi co gap han khong"
      })
  void coming_years_cover_the_next_three(String q) {
    assertThat(TimingIntent.detect(q, NOW).targetYears()).containsExactly(2026, 2027, 2028);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {"còn 27 | 2027", "thế 28 thì sao | 2028", "con 27 thi sao | 2027"})
  void a_bare_two_digit_follow_up_reads_as_a_year(String q, int year) {
    assertThat(TimingIntent.detectFollowUp(q, NOW).targetYears()).containsExactly(year);
  }

  @ParameterizedTest
  @ValueSource(strings = {"tôi 27 tuổi", "lương 27 triệu", "ngày 27 thì sao", "còn 90 thì sao"})
  void a_two_digit_follow_up_that_is_no_year_names_none(String q) {
    assertThat(TimingIntent.detectFollowUp(q, NOW).targetYears()).isEmpty();
  }

  /** Prod 2026-12-13: "càng về sau ... có tốt không" read as no time scope at all. */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "Càng về sau thì việc này có tốt không",
        "Sau này tôi có khá lên không",
        "Về lâu dài con đường này có ổn không",
        "Việc đó lâu dài có bền không",
        "Về già tôi có an nhàn không",
        "Cả đời tôi tiền bạc thế nào",
        "Tương lai xa của tôi ra sao",
        "ve sau co tot khong",
        "ve lau dai co on khong"
      })
  void the_long_run_is_detected_without_a_year_or_timing(String q) {
    TimingIntent intent = TimingIntent.detect(q, NOW);
    assertThat(intent.longRange()).as(q).isTrue();
    assertThat(intent.targetYears()).as(q).isEmpty();
    assertThat(intent.timing()).as(q).isFalse();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Năm sau tôi có nên mở công ty không",
        "Kể thêm đi",
        "Tháng nào trong năm đó tốt",
        "Sang năm thì sao",
        "Tôi có nên khởi nghiệp không"
      })
  void a_year_or_a_plain_follow_up_is_not_the_long_run(String q) {
    assertThat(TimingIntent.detect(q, NOW).longRange()).as(q).isFalse();
  }

  @Test
  void the_long_run_next_to_a_year_keeps_the_year() {
    TimingIntent intent = TimingIntent.detect("Năm sau và về sau thì sao", NOW);
    assertThat(intent.targetYears()).containsExactly(2027);
    assertThat(intent.longRange()).isTrue();
    assertThat(intent.withTiming())
        .isEqualTo(new TimingIntent(true, List.of(2027), true))
        .extracting(TimingIntent::timing)
        .isEqualTo(true);
  }
}
