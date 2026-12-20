package dev.platform.reading.tuvi.domain.folk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ChiTest {

  @Test
  void lunarYearMapsToItsBranch() {
    assertThat(Chi.ofLunarYear(1994)).isEqualTo(Chi.TUAT);
    assertThat(Chi.ofLunarYear(2027)).isEqualTo(Chi.MUI);
    assertThat(Chi.ofLunarYear(1984)).isEqualTo(Chi.TY);
    assertThat(Chi.ofLunarYear(2026)).isEqualTo(Chi.NGO);
  }

  @ParameterizedTest
  @CsvSource({
    "Zi,TY,Tý",
    "Chou,SUU,Sửu",
    "Yin,DAN,Dần",
    "Mao,MAO,Mão",
    "Chen,THIN,Thìn",
    "Si,TI,Tỵ",
    "Wu,NGO,Ngọ",
    "Wei,MUI,Mùi",
    "Shen,THAN,Thân",
    "You,DAU,Dậu",
    "Xu,TUAT,Tuất",
    "Hai,HOI,Hợi"
  })
  void chartKeyMapsToBranch(String key, Chi chi, String vi) {
    assertThat(Chi.ofChartKey(key)).isEqualTo(chi);
    assertThat(chi.vi()).isEqualTo(vi);
  }

  @Test
  void unknownChartKeyIsRejected() {
    assertThatThrownBy(() -> Chi.ofChartKey("Foo")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Chi.ofChartKey(null)).isInstanceOf(IllegalArgumentException.class);
  }
}
