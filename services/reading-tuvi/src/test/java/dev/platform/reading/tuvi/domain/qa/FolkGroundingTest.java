package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FolkGroundingTest {

  static final String LINE_2027 =
      "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027: tuổi Tuất gặp năm Mùi: hình Thái Tuế, phá Thái Tuế;"
          + " không gặp Tam Tai (ba năm Tam Tai kế tiếp: 2028, 2029, 2030); sao chiếu mệnh: Kế Đô;"
          + " hạn: Địa Võng. Chỉ nói như cách xem tuổi dân gian.";
  static final String LINE_2028 =
      "HẠN THEO TUỔI (DÂN GIAN) NĂM 2028: tuổi Tuất gặp năm Thân: không phạm Thái Tuế; Tam Tai"
          + " năm đầu (2028, 2029, 2030); sao chiếu mệnh: Thái Âm; hạn: Diêm Vương. Chỉ nói như"
          + " cách xem tuổi dân gian.";
  static final String WITH_LINE = "CHỦ ĐỀ: vận năm\nLÁ SỐ:\n- Cung Mệnh: Thiên Tướng\n" + LINE_2027;
  static final String WITHOUT_LINE =
      "Quy tắc 12: Dòng \"HẠN THEO TUỔI (DÂN GIAN) NĂM <năm>\" ...\nCHỦ ĐỀ: vận năm\nLÁ SỐ:\n";

  static final String KE_DO =
      "Theo cách xem tuổi dân gian, năm nay con gặp sao Kế Đô, nên giữ lời ăn tiếng nói.";

  @Test
  void a_star_the_line_names_said_as_folk_is_grounded() {
    assertThat(FolkGrounding.ungrounded(KE_DO, WITH_LINE)).isEmpty();
  }

  @Test
  void without_the_line_any_folk_word_is_ungrounded() {
    assertThat(FolkGrounding.ungrounded(KE_DO, WITHOUT_LINE)).contains("kế đô");
    assertThat(
            FolkGrounding.ungrounded(
                "Theo cách xem tuổi dân gian, năm nay con gặp Tam Tai.", WITHOUT_LINE))
        .contains("tam tai");
  }

  @Test
  void a_star_other_than_the_lines_is_ungrounded() {
    assertThat(
            FolkGrounding.ungrounded(
                "Theo cách xem tuổi dân gian, năm 2027 sao La Hầu chiếu mệnh con.", WITH_LINE))
        .contains("la hầu");
  }

  @Test
  void a_folk_word_not_called_folk_is_ungrounded() {
    assertThat(FolkGrounding.ungrounded("Năm 2027 con không gặp Tam Tai.", WITH_LINE)).isPresent();
    assertThat(FolkGrounding.ungrounded("Năm 2027 sao Kế Đô chiếu mệnh con.", WITH_LINE))
        .contains("kế đô");
  }

  @Test
  void kim_lau_absent_from_the_line_is_ungrounded() {
    assertThat(
            FolkGrounding.ungrounded(
                "Theo cách xem tuổi dân gian, năm 2027 con không phạm Kim Lâu.", WITH_LINE))
        .contains("kim lâu");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Thái Dương ở cung Mệnh giúp con sáng sủa.",
        "Thái Âm ở Tử Tức cho con hiền hòa.",
        "Thiên La và Địa Võng ở Nô Bộc nhắc con chọn bạn mà chơi.",
        "Những năm tuổi trẻ con còn vất vả.",
        "Lưu Thái Tuế ở cung Tật Ách, con giữ nhịp sống đều."
      })
  void tu_vi_names_shared_with_folk_need_no_line(String answer) {
    assertThat(FolkGrounding.ungrounded(answer, WITHOUT_LINE)).as(answer).isEmpty();
  }

  @Test
  void a_name_from_any_year_of_the_prompt_is_grounded() {
    String prompt = WITH_LINE + "\n" + LINE_2028 + "\nTƯ LIỆU:\n";
    assertThat(
            FolkGrounding.ungrounded(
                "Theo cách xem tuổi dân gian, năm 2027 con không gặp Tam Tai, sao Kế Đô; năm 2028"
                    + " là Tam Tai năm đầu, sao Thái Âm, hạn Diêm Vương.",
                prompt))
        .isEmpty();
  }

  @Test
  void case_and_old_tone_placement_do_not_matter() {
    String prompt = WITH_LINE.replace("Kế Đô", "Thủy Diệu");
    assertThat(
            FolkGrounding.ungrounded(
                "Theo cách xem tuổi Dân Gian, sao THUỶ DIỆU chiếu mệnh con năm 2027.", prompt))
        .isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Về Tam Tai, ta chỉ luận theo lá số của con, không xét theo tuổi.",
        "Về Kim Lâu, lá số không nói về hạn này cho người thân, ta chỉ luận lá số.",
        "Chuyện Tam Tai ta không bàn ở đây.",
        "Sao La Hầu không thuộc lá số tử vi của con.",
        "Kim Lâu thì lá số không nêu, ta chưa xét tới."
      })
  void a_disclaimer_naming_an_omen_needs_no_line(String answer) {
    assertThat(FolkGrounding.ungrounded(answer, WITHOUT_LINE)).as(answer).isEmpty();
  }

  /** A loose "không"/"có" is no disclaimer: these still claim the omen with no line behind it. */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "Năm nay con gặp Tam Tai, không có gì đáng ngại.",
        "Năm nay con gặp Tam Tai, không xem nhẹ được đâu.",
        "Năm nay con có Tam Tai, không nói trước được lành dữ.",
        "Sao La Hầu chiếu mệnh, không dựa vào ai được.",
        "Con không gặp Kim Lâu, có thể cưới."
      })
  void a_claim_with_a_loose_negation_is_ungrounded(String answer) {
    assertThat(FolkGrounding.ungrounded(answer, WITHOUT_LINE)).as(answer).isPresent();
  }

  @Test
  void a_quoted_header_in_the_rules_is_not_a_line() {
    // the system rule names the header inside quotes, never at the start of a line
    assertThat(
            FolkGrounding.ungrounded(
                "Theo cách xem tuổi dân gian, con gặp Tam Tai.",
                "12. Dòng \"HẠN THEO TUỔI (DÂN GIAN) NĂM <năm>\" chỉ khi có"))
        .contains("tam tai");
  }
}
