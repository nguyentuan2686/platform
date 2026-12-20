package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Invented wordings; a relative is named only as the asker's own ("<relation> <owner>"). */
class RelativeMentionTest {

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "con trai em bao giờ lấy vợ|con_trai",
        "mẹ con năm nay sức khỏe thế nào|me",
        "chồng tôi có ngoại tình không|chong",
        "vợ của em làm ăn ra sao|vo",
        "cháu gái tôi thi đại học có đỗ không|chau",
        "em trai mình bao giờ có việc|em_trai",
        "bố em có khỏe không|bo",
        "con gai toi co lay chong som khong|con_gai",
        "ba tôi năm nay có hạn không|bo",
        "má em dạo này ra sao|me",
        "anh trai tôi làm ăn thế nào|anh",
        "chi gai em co thanh cong khong|chi"
      })
  void findsTheRelative(String question, String code) {
    assertThat(RelativeMention.find(question)).isEqualTo(Optional.of(code));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "bao giờ con lấy chồng",
        "vợ tương lai của em thế nào",
        "em có nên tìm chồng năm nay không",
        "con muốn hỏi về sự nghiệp",
        "có con trai không",
        "khi nào em cưới vợ",
        "anh chị em trong nhà có hòa thuận không"
      })
  void ignoresTheAskersOwnQuestion(String question) {
    assertThat(RelativeMention.find(question)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   "})
  void emptyQuestion(String question) {
    assertThat(RelativeMention.find(question)).isEmpty();
    assertThat(RelativeMention.find(null)).isEmpty();
  }
}
