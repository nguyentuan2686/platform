package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.folk.FolkAgeOmens;
import dev.platform.reading.tuvi.domain.number.Gender;
import java.util.List;
import org.junit.jupiter.api.Test;

class FolkLinesTest {

  private static FolkAgeOmens omens(Gender gender, int year) {
    return FolkAgeOmens.of(1994, gender, year).orElseThrow();
  }

  @Test
  void a_year_without_tam_tai_names_the_next_run() {
    assertThat(FolkLines.line(omens(Gender.MALE, 2027), 2027, false, false))
        .isEqualTo(
            "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027: tuổi Tuất gặp năm Mùi: hình Thái Tuế, phá Thái"
                + " Tuế; không gặp Tam Tai (ba năm Tam Tai kế tiếp: 2028, 2029, 2030); sao chiếu"
                + " mệnh: Kế Đô; hạn: Địa Võng. Chỉ nói như cách xem tuổi dân gian.");
  }

  @Test
  void the_first_tam_tai_year_says_so() {
    assertThat(FolkLines.line(omens(Gender.MALE, 2028), 2028, false, false))
        .startsWith("HẠN THEO TUỔI (DÂN GIAN) NĂM 2028: tuổi Tuất gặp năm Thân: ")
        .contains("; Tam Tai năm đầu (2028, 2029, 2030); ")
        .endsWith(". Chỉ nói như cách xem tuổi dân gian.");
  }

  @Test
  void the_birth_year_branch_is_the_year_of_age_and_the_last_tam_tai() {
    assertThat(FolkLines.line(omens(Gender.MALE, 2030), 2030, false, false))
        .startsWith(
            "HẠN THEO TUỔI (DÂN GIAN) NĂM 2030: tuổi Tuất gặp năm Tuất: năm tuổi (trực Thái Tuế);"
                + " Tam Tai năm cuối (2028, 2029, 2030); ");
  }

  @Test
  void a_woman_gets_the_female_star() {
    String line = FolkLines.line(omens(Gender.FEMALE, 2027), 2027, false, false);
    assertThat(line).contains("sao chiếu mệnh: Thái Dương").doesNotContain("Kế Đô");
  }

  @Test
  void a_wedding_or_house_question_adds_kim_lau_and_hoang_oc() {
    String line = FolkLines.line(omens(Gender.MALE, 2027), 2027, true, true);
    assertThat(line)
        .contains("; Kim Lâu theo tuổi của con: không phạm")
        .contains("; Hoang Ốc: Nhất Cát (tốt)")
        .endsWith(". Chỉ nói như cách xem tuổi dân gian.");
    // tuổi mụ 37 (2030): 37 % 9 = 1, Kim Lâu Thân; Hoang Ốc 3 − 1 + 7 = 9 → 3, Tứ Tấn Tài
    assertThat(FolkLines.line(omens(Gender.MALE, 2030), 2030, true, true))
        .contains("Kim Lâu theo tuổi của con: phạm Kim Lâu Thân")
        .contains("Hoang Ốc: Tứ Tấn Tài (tốt)");
    // tuổi mụ 36 (2029): Hoang Ốc 3 − 1 + 6 = 8 → 2, Tam Địa Sát
    assertThat(FolkLines.line(omens(Gender.MALE, 2029), 2029, true, true))
        .contains("Hoang Ốc: Tam Địa Sát (xấu)");
    assertThat(FolkLines.line(omens(Gender.MALE, 2027), 2027, false, false))
        .doesNotContain("Kim Lâu", "Hoang Ốc");
  }

  @Test
  void no_relation_to_thai_tue_says_none() {
    // tuổi Tỵ (1965) gặp năm Mùi: no xung, hình, hại or phá
    FolkAgeOmens o = FolkAgeOmens.of(1965, Gender.FEMALE, 2027).orElseThrow();
    assertThat(FolkLines.line(o, 2027, false, false))
        .startsWith("HẠN THEO TUỔI (DÂN GIAN) NĂM 2027: tuổi Tỵ gặp năm Mùi: không phạm Thái Tuế;");
  }

  @Test
  void a_child_has_no_star_or_han() {
    // tuổi mụ 3: no Cửu Diệu (from 10), no bát hạn (from 11)
    FolkAgeOmens o = FolkAgeOmens.of(2025, Gender.MALE, 2027).orElseThrow();
    String line = FolkLines.line(o, 2027, false, false);
    assertThat(line).doesNotContain("sao chiếu mệnh", "hạn:");
    assertThat(line).endsWith(". Chỉ nói như cách xem tuổi dân gian.");
  }

  @Test
  void a_year_read_before_tet_names_the_lunar_year_it_still_is() {
    // asked as 2027 on 20/01/2027: the yearly layer is still Bính Ngọ, lunar 2026
    FolkAgeOmens o = FolkAgeOmens.of(1994, Gender.MALE, 2026).orElseThrow();
    assertThat(FolkLines.line(o, 2027, false, false))
        .startsWith(
            "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027: tuổi Tuất gặp năm Ngọ (trước Tết, vẫn là năm âm"
                + " lịch 2026): ");
  }

  @Test
  void no_line_carries_an_age_or_the_birth_year() {
    for (int year : List.of(2026, 2027, 2028, 2029, 2030, 2031)) {
      for (Gender g : Gender.values()) {
        String line = FolkLines.line(omens(g, year), year, true, true);
        int age = year - 1994 + 1;
        assertThat(line).as(line).doesNotContain(String.valueOf(age), "1994", "tuổi mụ");
      }
    }
  }
}
