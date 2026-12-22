package dev.platform.reading.tuvi.domain.folk;

import static dev.platform.reading.tuvi.domain.folk.ThaiTueRelation.HAI;
import static dev.platform.reading.tuvi.domain.folk.ThaiTueRelation.HINH;
import static dev.platform.reading.tuvi.domain.folk.ThaiTueRelation.PHA;
import static dev.platform.reading.tuvi.domain.folk.ThaiTueRelation.TRUC;
import static dev.platform.reading.tuvi.domain.folk.ThaiTueRelation.XUNG;
import static dev.platform.reading.tuvi.domain.number.Gender.FEMALE;
import static dev.platform.reading.tuvi.domain.number.Gender.MALE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.reading.tuvi.domain.folk.TamTai.Position;
import dev.platform.reading.tuvi.domain.number.Gender;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class FolkAgeOmensTest {

  @Nested
  class TamTaiRule {

    @ParameterizedTest
    @CsvSource({
      "1994,2028,DAU,2028",
      "1994,2029,GIUA,2028",
      "1994,2030,CUOI,2028",
      "1984,2022,DAU,2022",
      "1984,2023,GIUA,2022",
      "1984,2024,CUOI,2022",
      "1987,2025,DAU,2025",
      "1987,2026,GIUA,2025",
      "1987,2027,CUOI,2025",
      "1993,2031,DAU,2031",
      "1993,2032,GIUA,2031",
      "1993,2033,CUOI,2031"
    })
    void positionInsideTheRun(int birth, int view, Position position, int first) {
      TamTai tamTai = TamTai.at(Chi.ofLunarYear(birth), view).orElseThrow();
      assertThat(tamTai.position()).isEqualTo(position);
      assertThat(tamTai.years()).containsExactly(first, first + 1, first + 2);
    }

    @Test
    void outsideTheRunIsEmptyAndPointsToTheNextRun() {
      assertThat(TamTai.at(Chi.TUAT, 2027)).isEmpty();
      assertThat(TamTai.nextRun(Chi.TUAT, 2027)).containsExactly(2028, 2029, 2030);
      assertThat(TamTai.nextRun(Chi.TUAT, 2031)).containsExactly(2040, 2041, 2042);
    }

    @Test
    void nextRunInsideTheRunIsTheCurrentRun() {
      assertThat(TamTai.nextRun(Chi.TUAT, 2029)).containsExactly(2028, 2029, 2030);
      assertThat(TamTai.nextRun(Chi.TUAT, 2030)).containsExactly(2028, 2029, 2030);
    }

    @Test
    void positionLabels() {
      assertThat(Position.DAU.vi()).isEqualTo("năm đầu");
      assertThat(Position.GIUA.vi()).isEqualTo("năm giữa");
      assertThat(Position.CUOI.vi()).isEqualTo("năm cuối");
      assertThat(Position.DAU.key()).isEqualTo("Dau");
      assertThat(Position.GIUA.key()).isEqualTo("Giua");
      assertThat(Position.CUOI.key()).isEqualTo("Cuoi");
    }
  }

  @Nested
  class ThaiTueRule {

    @Test
    void tuatByYear() {
      assertThat(ThaiTueRelation.of(Chi.TUAT, Chi.ofLunarYear(2030))).containsExactly(TRUC);
      assertThat(ThaiTueRelation.of(Chi.TUAT, Chi.ofLunarYear(2024))).containsExactly(XUNG);
      assertThat(ThaiTueRelation.of(Chi.TUAT, Chi.ofLunarYear(2027))).containsExactly(HINH, PHA);
      assertThat(ThaiTueRelation.of(Chi.TUAT, Chi.ofLunarYear(2026))).isEmpty();
    }

    @Test
    void year2027MuiByBirthBranch() {
      assertThat(ThaiTueRelation.of(Chi.MUI, Chi.MUI)).containsExactly(TRUC);
      assertThat(ThaiTueRelation.of(Chi.SUU, Chi.MUI)).containsExactly(XUNG, HINH);
      assertThat(ThaiTueRelation.of(Chi.TUAT, Chi.MUI)).containsExactly(HINH, PHA);
      assertThat(ThaiTueRelation.of(Chi.TY, Chi.MUI)).containsExactly(HAI);
      assertThat(ThaiTueRelation.of(Chi.DAN, Chi.MUI)).isEmpty();
    }

    @Test
    void year2026NgoByBirthBranch() {
      assertThat(ThaiTueRelation.of(Chi.NGO, Chi.NGO)).containsExactly(TRUC);
      assertThat(ThaiTueRelation.of(Chi.TY, Chi.NGO)).containsExactly(XUNG);
      assertThat(ThaiTueRelation.of(Chi.SUU, Chi.NGO)).containsExactly(HAI);
      assertThat(ThaiTueRelation.of(Chi.MAO, Chi.NGO)).containsExactly(PHA);
    }

    @Test
    void combinedRelations() {
      assertThat(ThaiTueRelation.of(Chi.DAN, Chi.TI)).containsExactly(HINH, HAI);
      assertThat(ThaiTueRelation.of(Chi.DAN, Chi.THAN)).containsExactly(XUNG, HINH);
    }

    @Test
    void relationIsSymmetric() {
      for (Chi a : Chi.values()) {
        for (Chi b : Chi.values()) {
          assertThat(ThaiTueRelation.of(a, b)).isEqualTo(ThaiTueRelation.of(b, a));
        }
      }
    }

    @Test
    void selfPunishmentIsOnlyTheBirthYear() {
      for (Chi c : List.of(Chi.THIN, Chi.NGO, Chi.DAU, Chi.HOI)) {
        assertThat(ThaiTueRelation.of(c, c)).containsExactly(TRUC);
      }
    }

    @Test
    void labels() {
      assertThat(TRUC.vi()).isEqualTo("năm tuổi (trực Thái Tuế)");
      assertThat(XUNG.vi()).isEqualTo("xung Thái Tuế");
      assertThat(HINH.vi()).isEqualTo("hình Thái Tuế");
      assertThat(HAI.vi()).isEqualTo("hại Thái Tuế");
      assertThat(PHA.vi()).isEqualTo("phá Thái Tuế");
      assertThat(Arrays.stream(ThaiTueRelation.values()).map(ThaiTueRelation::key))
          .containsExactly("Truc", "Xung", "Hinh", "Hai", "Pha");
    }
  }

  @Nested
  class CuuDieuRule {

    @ParameterizedTest
    @CsvSource({
      "28,LA_HAU,KE_DO",
      "29,THO_TU,VAN_HON",
      "30,THUY_DIEU,MOC_DUC",
      "31,THAI_BACH,THAI_AM",
      "32,THAI_DUONG,THO_TU",
      "33,VAN_HON,LA_HAU",
      "34,KE_DO,THAI_DUONG",
      "35,THAI_AM,THAI_BACH",
      "36,MOC_DUC,THUY_DIEU",
      "38,THO_TU,VAN_HON",
      "48,THUY_DIEU,MOC_DUC",
      "53,THAI_AM,THAI_BACH",
      "58,THAI_BACH,THAI_AM",
      "56,THO_TU,VAN_HON",
      "10,LA_HAU,KE_DO",
      "19,LA_HAU,KE_DO",
      "37,LA_HAU,KE_DO"
    })
    void starByAgeAndGender(int tuoiMu, CuuDieu male, CuuDieu female) {
      assertThat(CuuDieu.of(tuoiMu, MALE)).contains(male);
      assertThat(CuuDieu.of(tuoiMu, FEMALE)).contains(female);
    }

    @Test
    void noStarUnderTen() {
      assertThat(CuuDieu.of(9, MALE)).isEmpty();
      assertThat(CuuDieu.of(9, FEMALE)).isEmpty();
    }

    @Test
    void labels() {
      assertThat(Arrays.stream(CuuDieu.values()).map(CuuDieu::vi))
          .containsExactly(
              "La Hầu",
              "Thổ Tú",
              "Thủy Diệu",
              "Thái Bạch",
              "Thái Dương",
              "Vân Hớn",
              "Kế Đô",
              "Thái Âm",
              "Mộc Đức");
      assertThat(Arrays.stream(CuuDieu.values()).map(CuuDieu::key))
          .containsExactly(
              "LaHau",
              "ThoTu",
              "ThuyDieu",
              "ThaiBach",
              "ThaiDuong",
              "VanHon",
              "KeDo",
              "ThaiAm",
              "MocDuc");
    }
  }

  @Nested
  class BatHanRule {

    /** The reference age table of the plan, copied verbatim. */
    private static final Object[][] TABLE = {
      {
        BatHan.HUYNH_TUYEN,
        new int[] {18, 27, 36, 45, 54, 63, 72, 81, 89, 90, 98},
        new int[] {14, 23, 32, 41, 49, 50, 58, 67, 76, 85, 94}
      },
      {
        BatHan.TAM_KHEO,
        new int[] {11, 19, 20, 28, 37, 46, 55, 64, 73, 82, 91},
        new int[] {13, 22, 31, 39, 40, 48, 57, 66, 75, 84, 93}
      },
      {
        BatHan.NGU_MO,
        new int[] {12, 21, 29, 30, 38, 47, 56, 65, 74, 83, 92},
        new int[] {12, 21, 29, 30, 38, 47, 56, 65, 74, 83, 92}
      },
      {
        BatHan.THIEN_TINH,
        new int[] {13, 22, 31, 39, 40, 48, 57, 66, 75, 84, 93},
        new int[] {11, 19, 20, 28, 37, 46, 55, 64, 73, 82, 91}
      },
      {
        BatHan.TOAN_TAN,
        new int[] {14, 23, 32, 41, 49, 50, 58, 67, 76, 85, 94},
        new int[] {18, 27, 36, 45, 54, 63, 72, 81, 89, 90, 98}
      },
      {
        BatHan.THIEN_LA,
        new int[] {15, 24, 33, 42, 51, 59, 60, 68, 77, 86, 95},
        new int[] {17, 26, 35, 44, 53, 62, 71, 79, 80, 88, 97}
      },
      {
        BatHan.DIA_VONG,
        new int[] {16, 25, 34, 43, 52, 61, 69, 70, 78, 87, 96},
        new int[] {16, 25, 34, 43, 52, 61, 69, 70, 78, 87, 96}
      },
      {
        BatHan.DIEM_VUONG,
        new int[] {17, 26, 35, 44, 53, 62, 71, 79, 80, 88, 97},
        new int[] {15, 24, 33, 42, 51, 59, 60, 68, 77, 86, 95}
      }
    };

    static Stream<Arguments> referenceTable() {
      List<Arguments> rows = new ArrayList<>();
      for (Object[] row : TABLE) {
        for (int age : (int[]) row[1]) {
          rows.add(Arguments.of(age, MALE, row[0]));
        }
        for (int age : (int[]) row[2]) {
          rows.add(Arguments.of(age, FEMALE, row[0]));
        }
      }
      return rows.stream();
    }

    @ParameterizedTest(name = "{1} {0} -> {2}")
    @MethodSource("referenceTable")
    void matchesTheReferenceAgeTable(int tuoiMu, Gender gender, BatHan expected) {
      assertThat(BatHan.of(tuoiMu, gender)).contains(expected);
    }

    @Test
    void referenceTableHasSixteenRowsOfElevenAges() {
      assertThat(referenceTable()).hasSize(16 * 11);
    }

    @Test
    void specialCases() {
      assertThat(BatHan.of(10, MALE)).isEmpty();
      assertThat(BatHan.of(10, FEMALE)).isEmpty();
      assertThat(BatHan.of(19, MALE)).contains(BatHan.TAM_KHEO);
      assertThat(BatHan.of(20, MALE)).contains(BatHan.TAM_KHEO);
      assertThat(BatHan.of(59, FEMALE)).contains(BatHan.DIEM_VUONG);
      assertThat(BatHan.of(60, FEMALE)).contains(BatHan.DIEM_VUONG);
      assertThat(BatHan.of(56, MALE)).contains(BatHan.NGU_MO);
      assertThat(BatHan.of(56, FEMALE)).contains(BatHan.NGU_MO);
      assertThat(BatHan.of(34, MALE)).contains(BatHan.DIA_VONG);
      assertThat(BatHan.of(34, FEMALE)).contains(BatHan.DIA_VONG);
    }

    @Test
    void keys() {
      assertThat(Arrays.stream(BatHan.values()).map(BatHan::key))
          .containsExactlyInAnyOrder(
              "HuynhTuyen",
              "TamKheo",
              "NguMo",
              "ThienTinh",
              "ToanTan",
              "ThienLa",
              "DiaVong",
              "DiemVuong");
      assertThat(BatHan.HUYNH_TUYEN.vi()).isEqualTo("Huỳnh Tuyền");
      assertThat(BatHan.DIEM_VUONG.vi()).isEqualTo("Diêm Vương");
    }
  }

  @Nested
  class KimLauRule {

    @ParameterizedTest
    @CsvSource({
      "19,THAN",
      "26,LUC_SUC",
      "28,THAN",
      "30,THE",
      "33,TU",
      "12,THE",
      "15,TU",
      "17,LUC_SUC"
    })
    void kimLau(int tuoiMu, KimLau expected) {
      assertThat(KimLau.of(tuoiMu)).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(ints = {27, 34, 25})
    void notKimLau(int tuoiMu) {
      assertThat(KimLau.of(tuoiMu)).isEmpty();
    }

    @Test
    void labels() {
      assertThat(Arrays.stream(KimLau.values()).map(KimLau::vi))
          .containsExactly("Kim Lâu Thân", "Kim Lâu Thê", "Kim Lâu Tử", "Kim Lâu Lục Súc");
      assertThat(Arrays.stream(KimLau.values()).map(KimLau::key))
          .containsExactly("Than", "The", "Tu", "LucSuc");
    }
  }

  @Nested
  class HoangOcRule {

    @ParameterizedTest
    @CsvSource({
      "10,NHAT_CAT",
      "12,TAM_DIA_SAT",
      "25,NHAT_CAT",
      "33,LUC_HOANG_OC",
      "34,NHAT_CAT",
      "36,TAM_DIA_SAT",
      "37,TU_TAN_TAI",
      "40,TU_TAN_TAI",
      "41,NGU_THO_TU",
      "45,TAM_DIA_SAT",
      "60,LUC_HOANG_OC",
      "70,NHAT_CAT"
    })
    void palace(int tuoiMu, HoangOc expected) {
      assertThat(HoangOc.of(tuoiMu)).contains(expected);
    }

    @Test
    void noneUnderTen() {
      assertThat(HoangOc.of(9)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
        ints = {12, 14, 15, 18, 21, 23, 24, 27, 30, 32, 33, 36, 38, 39, 41, 42, 45, 50, 60, 63})
    void badAges(int tuoiMu) {
      assertThat(HoangOc.of(tuoiMu)).hasValueSatisfying(h -> assertThat(h.bad()).isTrue());
    }

    @Test
    void labels() {
      assertThat(Arrays.stream(HoangOc.values()).map(HoangOc::vi))
          .containsExactly(
              "Nhất Cát", "Nhì Nghi", "Tam Địa Sát", "Tứ Tấn Tài", "Ngũ Thọ Tử", "Lục Hoang Ốc");
      assertThat(Arrays.stream(HoangOc.values()).map(HoangOc::key))
          .containsExactly("NhatCat", "NhiNghi", "TamDiaSat", "TuTanTai", "NguThoTu", "LucHoangOc");
      assertThat(Arrays.stream(HoangOc.values()).filter(HoangOc::bad))
          .containsExactly(HoangOc.TAM_DIA_SAT, HoangOc.NGU_THO_TU, HoangOc.LUC_HOANG_OC);
    }
  }

  @Nested
  class Combined {

    @Test
    void giapTuatMaleIn2027() {
      FolkAgeOmens o = FolkAgeOmens.of(1994, MALE, 2027).orElseThrow();
      assertThat(o.viewLunarYear()).isEqualTo(2027);
      assertThat(o.tuoiMu()).isEqualTo(34);
      assertThat(o.birthChi()).isEqualTo(Chi.TUAT);
      assertThat(o.yearChi()).isEqualTo(Chi.MUI);
      assertThat(o.thaiTue()).containsExactly(HINH, PHA);
      assertThat(o.tamTai()).isEmpty();
      assertThat(o.tamTaiRun()).containsExactly(2028, 2029, 2030);
      assertThat(o.sao()).contains(CuuDieu.KE_DO);
      assertThat(o.han()).contains(BatHan.DIA_VONG);
      assertThat(o.kimLau()).isEmpty();
      assertThat(o.hoangOc()).contains(HoangOc.NHAT_CAT);
    }

    @Test
    void giapTuatFemaleIn2027GetsTheFemaleStar() {
      FolkAgeOmens o = FolkAgeOmens.of(1994, FEMALE, 2027).orElseThrow();
      assertThat(o.sao()).contains(CuuDieu.THAI_DUONG);
      assertThat(o.han()).contains(BatHan.DIA_VONG);
    }

    @Test
    void tamTaiYearIsReported() {
      FolkAgeOmens o = FolkAgeOmens.of(1994, MALE, 2028).orElseThrow();
      assertThat(o.tamTai()).map(TamTai::position).contains(Position.DAU);
      assertThat(o.tamTaiRun()).containsExactly(2028, 2029, 2030);
    }

    @Test
    void notBornYetIsEmpty() {
      assertThat(FolkAgeOmens.of(2030, MALE, 2027)).isEmpty();
      assertThat(FolkAgeOmens.of(2027, MALE, 2027)).map(FolkAgeOmens::tuoiMu).contains(1);
    }

    @Test
    void toStringRedactsTheAge() {
      String s = FolkAgeOmens.of(1994, MALE, 2027).orElseThrow().toString();
      assertThat(s).doesNotContain("34").doesNotContain("1994").contains("redacted");
    }

    @Test
    void viewLunarYearFollowsTheLayerBranch() {
      assertThat(FolkAgeOmens.viewLunarYear(2027, "Wei")).isEqualTo(2027);
      assertThat(FolkAgeOmens.viewLunarYear(2027, "Wu")).isEqualTo(2026);
      assertThatThrownBy(() -> FolkAgeOmens.viewLunarYear(2027, "Zi"))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }
}
