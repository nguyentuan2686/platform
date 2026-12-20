package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;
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
        "chi gai em co thanh cong khong|chi",
        "anh tôi làm ăn thế nào|anh",
        "chị tôi có chồng chưa|chi",
        "em gái tôi bao giờ đi làm|em_gai",
        "vo toi nam nay the nao|vo",
        "bà xã tôi có khỏe không|vo",
        "ông xã em dạo này ra sao|chong",
        "cha tôi năm nay có hạn không|bo",
        "u em dạo này ra sao|me",
        "ck em có khỏe không|chong",
        "con gái tôi sau này thế nào|con_gai",
        "bố em sau này có khỏe không|bo",
        "con trai em tương lai có giỏi không|con_trai",
        "mẹ em và bố em ai khỏe hơn|me"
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
        "anh chị em trong nhà có hòa thuận không",
        // the asker's own marriage and family
        "bao giờ anh có vợ con",
        "khi nào em có chồng con",
        "chồng em sau này thế nào",
        "chồng em tương lai thế nào",
        "mẹ con mình có hợp không",
        "bố con mình có hợp không",
        "bao giờ em lấy chồng em",
        // a third person's relative
        "vợ anh ấy làm ăn ra sao",
        "mẹ chị ấy có khỏe không",
        "con trai anh ta học thế nào",
        "bố em ấy có khỏe không",
        // two relations in one phrase: the caller asks which one
        "bố mẹ tôi năm nay có khỏe không",
        "anh chị tôi có hòa thuận không",
        "vợ con tôi năm nay thế nào",
        "ba má em có khỏe không",
        "ông bà tôi có khỏe không"
      })
  void ignoresWhatIsNotOneRelative(String question) {
    assertThat(RelativeMention.find(question)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   "})
  void emptyQuestion(String question) {
    assertThat(RelativeMention.find(question)).isEmpty();
    assertThat(RelativeMention.find(null)).isEmpty();
    assertThat(RelativeMention.group(question)).isEmpty();
    assertThat(RelativeMention.group(null)).isEmpty();
  }

  /** Ruling (Task 7): two relations in one phrase let the caller choose among those relatives. */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "bố mẹ tôi năm nay có khỏe không|bo me",
        "ba má em có khỏe không|bo me",
        "cha mẹ của con năm nay thế nào|bo me",
        "bo me toi nam nay co khoe khong|bo me",
        "anh chị tôi có hòa thuận không|anh chi em_trai em_gai",
        "anh chị em của tôi làm ăn ra sao|anh chi em_trai em_gai",
        "vợ con tôi năm nay thế nào|vo con_trai con_gai",
        "chồng con em có khỏe không|chong con_trai con_gai",
        "con cái tôi sau này ra sao|con_trai con_gai"
      })
  void namesAFamilyGroup(String question, String codes) {
    assertThat(RelativeMention.group(question))
        .isEqualTo(Optional.of(java.util.Set.of(codes.split(" "))));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "vợ chồng em năm nay có hòa thuận không",
        "mẹ con mình có hợp không",
        "anh chị em trong nhà có hòa thuận không",
        "con trai em bao giờ lấy vợ",
        "ông bà tôi có khỏe không",
        "bố mẹ anh ấy có khỏe không",
        "bao giờ anh có vợ con"
      })
  void namesNoFamilyGroup(String question) {
    assertThat(RelativeMention.group(question)).isEmpty();
  }

  /** Review I1: the relative read for is masked; another person stays. */
  @Test
  void withoutRelationMasksOnlyThatRelative() {
    assertThat(RelativeMention.withoutRelation("Con trai tôi sinh năm 2015 thế nào", "con_trai"))
        .startsWith("nó sinh năm");
    assertThat(RelativeMention.withoutRelation("con trai toi sinh nam 2015", "con_trai"))
        .startsWith("nó sinh nam");
    assertThat(RelativeMention.withoutRelation("Mẹ tôi sinh năm 1960", "con_trai"))
        .startsWith("mẹ tôi sinh");
    assertThat(RelativeMention.withoutRelation("Bạn tôi ra sao", "khac"))
        .contains("bạn tôi ra sao");
  }
}
