package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AnsweredTopicTest {

  private static QaTopic of(QaTopic chip, String question) {
    return AnsweredTopic.of(chip, question);
  }

  @Test
  void a_love_question_under_the_health_chip_is_answered_as_love() {
    assertThat(of(QaTopic.SucKhoe, "Tình duyên năm sau như thế nào")).isEqualTo(QaTopic.TinhDuyen);
    assertThat(of(QaTopic.SucKhoe, "bao giờ tôi lấy chồng")).isEqualTo(QaTopic.TinhDuyen);
    assertThat(of(QaTopic.TaiLoc, "vợ chồng tôi có hợp nhau không")).isEqualTo(QaTopic.TinhDuyen);
    assertThat(of(QaTopic.GiaDao, "người yêu cũ có quay lại không")).isEqualTo(QaTopic.TinhDuyen);
  }

  @Test
  void each_life_area_maps_to_its_chip() {
    assertThat(of(QaTopic.TinhDuyen, "năm nay tôi có kiếm được nhiều tiền không"))
        .isEqualTo(QaTopic.TaiLoc);
    assertThat(of(QaTopic.TinhDuyen, "tôi có nên chuyển việc không")).isEqualTo(QaTopic.SuNghiep);
    assertThat(of(QaTopic.TinhDuyen, "năm sau tôi có được thăng chức không"))
        .isEqualTo(QaTopic.SuNghiep);
    assertThat(of(QaTopic.TaiLoc, "sức khỏe của tôi năm nay ra sao")).isEqualTo(QaTopic.SucKhoe);
    assertThat(of(QaTopic.SuNghiep, "bố mẹ tôi năm nay có bình an không"))
        .isEqualTo(QaTopic.GiaDao);
    assertThat(of(QaTopic.SuNghiep, "bao giờ tôi có con")).isEqualTo(QaTopic.GiaDao);
    assertThat(of(QaTopic.SuNghiep, "anh chị em trong nhà có hòa thuận không"))
        .isEqualTo(QaTopic.GiaDao);
    // buying a house or land is an asset question (Điền Trạch is a Tài lộc palace)
    assertThat(of(QaTopic.SucKhoe, "năm nay tôi có mua được nhà không")).isEqualTo(QaTopic.TaiLoc);
    assertThat(of(QaTopic.TinhDuyen, "Năm sau có nên mua đất không?")).isEqualTo(QaTopic.TaiLoc);
    // under Gia đạo a house stays a family matter
    assertThat(of(QaTopic.GiaDao, "Năm nay sửa nhà có được không?")).isEqualTo(QaTopic.GiaDao);
  }

  @Test
  void a_question_about_the_year_luck_alone_is_answered_as_van_nam() {
    assertThat(of(QaTopic.SucKhoe, "vận hạn năm sau của tôi thế nào")).isEqualTo(QaTopic.VanNam);
    assertThat(of(QaTopic.TinhDuyen, "năm tuổi có gặp hạn gì không")).isEqualTo(QaTopic.VanNam);
  }

  /** Eval 2026-12-08: "công việc" under Tình duyên was answered as love. */
  @Test
  void work_in_general_is_a_career_question() {
    assertThat(of(QaTopic.TinhDuyen, "Công việc năm nay có ổn không?")).isEqualTo(QaTopic.SuNghiep);
    assertThat(of(QaTopic.SucKhoe, "sự nghiệp năm sau thế nào")).isEqualTo(QaTopic.SuNghiep);
    assertThat(of(QaTopic.TinhDuyen, "cv nam nay co on k")).isEqualTo(QaTopic.SuNghiep);
  }

  /**
   * Eval 2026-12-08: a parent's (or child's, sibling's) health is read from the family palaces, not
   * from the asker's own Tật Ách: Gia đạo, whatever the chip.
   */
  @Test
  void a_relative_s_health_is_a_family_question() {
    assertThat(of(QaTopic.VanNam, "Bố mẹ tôi năm nay có khỏe không?")).isEqualTo(QaTopic.GiaDao);
    assertThat(of(QaTopic.SucKhoe, "mẹ tôi sức khỏe năm nay ra sao")).isEqualTo(QaTopic.GiaDao);
    assertThat(of(QaTopic.TaiLoc, "bố mẹ e năm sau có khỏe k")).isEqualTo(QaTopic.GiaDao);
    assertThat(of(QaTopic.SucKhoe, "con tôi năm sau có hay ốm đau không"))
        .isEqualTo(QaTopic.GiaDao);
    // the asker's own health stays health
    assertThat(of(QaTopic.GiaDao, "sức khỏe của tôi năm nay ra sao")).isEqualTo(QaTopic.SucKhoe);
  }

  @Test
  void a_stock_loss_with_a_fortune_question_is_tai_loc() {
    assertThat(
            of(
                QaTopic.SuNghiep,
                "Năm nay tôi bị lỗ chứng khoán khá nhiều, năm sau có gỡ lại được không"))
        .isEqualTo(QaTopic.TaiLoc);
  }

  @Test
  void the_chip_stays_when_the_question_names_it() {
    assertThat(of(QaTopic.SuNghiep, "chồng tôi có được thăng chức không"))
        .isEqualTo(QaTopic.SuNghiep);
    assertThat(of(QaTopic.TinhDuyen, "tình duyên năm sau thế nào")).isEqualTo(QaTopic.TinhDuyen);
  }

  @Test
  void the_chip_stays_when_the_question_is_ambiguous() {
    // nothing named, or a bare time question: the chip says what it is about
    assertThat(of(QaTopic.SucKhoe, "năm sau tôi thế nào")).isEqualTo(QaTopic.SucKhoe);
    assertThat(of(QaTopic.TaiLoc, "xin thầy xem giúp con")).isEqualTo(QaTopic.TaiLoc);
    // several areas other than the chip
    assertThat(of(QaTopic.SucKhoe, "tiền bạc và tình duyên năm sau ra sao"))
        .isEqualTo(QaTopic.SucKhoe);
    // an area without a chip of its own (business is career and money)
    assertThat(of(QaTopic.SucKhoe, "kinh doanh năm sau có lãi không")).isEqualTo(QaTopic.SucKhoe);
    assertThat(of(QaTopic.SucKhoe, "đi du học có nhiều tiền không")).isEqualTo(QaTopic.SucKhoe);
    assertThat(of(QaTopic.TinhDuyen, null)).isEqualTo(QaTopic.TinhDuyen);
  }

  @Test
  void the_luck_of_an_area_keeps_the_area() {
    assertThat(of(QaTopic.VanNam, "vận hạn tình duyên năm sau")).isEqualTo(QaTopic.TinhDuyen);
    assertThat(of(QaTopic.SucKhoe, "tình duyên năm tuổi có xui không"))
        .isEqualTo(QaTopic.TinhDuyen);
  }
}
