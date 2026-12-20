package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.domain.qa.PiiScrubber;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Invented wordings; the detector sees the question as the model would (dates hidden). */
class OtherPersonChartTest {

  private static boolean asks(String question) {
    return OtherPersonChart.asks(PiiScrubber.scrub(question));
  }

  /** Manual test 2026-12-13 (FB4): answered from the asker's own chart and charged. */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "Xem giúp lá số của bạn gái tôi sinh ngày 3/5/1996, năm sau thế nào",
        "Lá số của vợ tôi năm nay ra sao",
        "lá số chồng em có tốt không",
        "Bạn trai tôi sinh năm 1995 có hợp với tôi không",
        "Anh trai tôi sinh ngày 12 tháng 3 năm 1990, sự nghiệp anh ấy thế nào",
        "Con gái tôi sinh năm 2015 sau này học hành ra sao",
        "Người sinh năm 1993 có hợp với tôi không",
        "người sinh năm 1992 hợp tuổi tôi không",
        "la so cua vo toi nam nay the nao",
        "ban gai toi sinh ngay 12/3/1998 co hop toi khong",
        "nguoi sinh nam 1993 co hop voi toi khong"
      })
  void another_persons_chart_or_birth_data_is_detected(String question) {
    assertThat(asks(question)).as(question).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Bố mẹ tôi năm nay có khỏe không",
        "Con sinh năm 1994, năm nay sự nghiệp thế nào",
        "Tôi sinh năm 1994 hợp nghề gì",
        "Khi nào tôi nên sinh con",
        "Vợ chồng tôi năm sau có hòa thuận không",
        "Lá số của tôi năm nay ra sao",
        "Lá số của con có gì đặc biệt",
        "Năm nay tôi có hợp làm ăn với người sinh năm Dần không",
        "Con tôi sinh năm nào thì tốt",
        "em sinh năm 1996, bao giờ em lấy chồng"
      })
  void the_askers_own_chart_and_family_questions_are_not(String question) {
    assertThat(asks(question)).as(question).isFalse();
  }
}
