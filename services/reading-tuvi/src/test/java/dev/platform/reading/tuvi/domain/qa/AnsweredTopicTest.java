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
    assertThat(of(QaTopic.SucKhoe, "năm nay tôi có mua được nhà không")).isEqualTo(QaTopic.GiaDao);
  }

  @Test
  void a_question_about_the_year_luck_alone_is_answered_as_van_nam() {
    assertThat(of(QaTopic.SucKhoe, "vận hạn năm sau của tôi thế nào")).isEqualTo(QaTopic.VanNam);
    assertThat(of(QaTopic.TinhDuyen, "năm tuổi có gặp hạn gì không")).isEqualTo(QaTopic.VanNam);
  }

  @Test
  void the_chip_stays_when_the_question_names_it() {
    // health and parents: the chip is one of them
    assertThat(of(QaTopic.SucKhoe, "mẹ tôi sức khỏe năm nay ra sao")).isEqualTo(QaTopic.SucKhoe);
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
