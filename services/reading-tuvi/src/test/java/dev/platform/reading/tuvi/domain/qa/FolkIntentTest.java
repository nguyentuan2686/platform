package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FolkIntentTest {

  @Test
  void a_tam_tai_question_asks_directly() {
    assertThat(FolkIntent.detect("tuổi Tuất năm nào vào tam tai"))
        .isEqualTo(new FolkIntent(true, false, false));
  }

  @Test
  void an_unaccented_thai_tue_question_asks_directly() {
    assertThat(FolkIntent.detect("nam nay toi co pham thai tue khong").direct()).isTrue();
  }

  @Test
  void a_wedding_kim_lau_question_is_direct_and_a_wedding() {
    FolkIntent i = FolkIntent.detect("năm sau cưới có phạm kim lâu không");
    assertThat(i.direct()).isTrue();
    assertThat(i.wedding()).isTrue();
  }

  @Test
  void building_a_house_is_a_house_question() {
    assertThat(FolkIntent.detect("2027 xây nhà được không").house()).isTrue();
    assertThat(FolkIntent.detect("nam sau dong tho duoc khong").house()).isTrue();
    assertThat(FolkIntent.detect("tuổi này có phạm hoang ốc không"))
        .isEqualTo(new FolkIntent(true, false, true));
  }

  @Test
  void a_wedding_without_kim_lau_is_a_wedding_but_not_direct() {
    assertThat(FolkIntent.detect("năm 2027 tôi có nên cưới không"))
        .isEqualTo(new FolkIntent(false, true, false));
  }

  @Test
  void an_ordinary_question_asks_nothing_folk() {
    assertThat(FolkIntent.detect("sự nghiệp năm nay"))
        .isEqualTo(new FolkIntent(false, false, false));
    assertThat(FolkIntent.detect(null)).isEqualTo(new FolkIntent(false, false, false));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"thái dương ở mệnh", "những năm tuổi trẻ tôi thế nào", "sao thái âm ở phu thê"})
  void tu_vi_star_names_and_youth_are_not_folk(String q) {
    assertThat(FolkIntent.detect(q).direct()).as(q).isFalse();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "năm tuổi có xui không thầy",
        "co bi tam tai khong",
        "sao hạn năm nay",
        "sao chiếu mệnh của tôi năm 2027",
        "năm nay tôi xung thái tuế à",
        "nam nay co pham kim lau khong"
      })
  void each_folk_wording_asks_directly(String q) {
    assertThat(FolkIntent.detect(q).direct()).as(q).isTrue();
  }
}
