package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict.Stage;
import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict.StageVerdict;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Reason;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Main fixture: Phu Thê (Dậu) in Tuần and Triệt, tam phương Quan Lộc (Mão, Đào Hoa, đại hạn 46–55),
 * Phúc Đức (Sửu, Liêm Trinh natal Hóa Lộc, đại hạn 26–35), Thiên Di (Tỵ, Hồng Loan, đại hạn 66–75);
 * Tài Bạch (Mùi) has tam phương Phúc Đức, Mệnh (đại hạn 6–15) and Quan Lộc. Đại hạn run from 6 to
 * 85 for the three stages (tiền: midpoint before 31, trung: before 51, hậu: the rest).
 */
class LifeStageVerdictTest {

  final Chart chart = ChartFixture.load();

  @Test
  void the_decades_group_into_three_stages_with_their_ages() {
    List<StageVerdict> v = LifeStageVerdict.of(chart, QaTopic.TaiLoc);

    assertThat(v).extracting(StageVerdict::stage).containsExactly(Stage.values());
    assertThat(v).extracting(StageVerdict::fromAge).containsExactly(6, 36, 56);
    assertThat(v).extracting(StageVerdict::toAge).containsExactly(35, 55, 85);
  }

  @Test
  void wealth_a_decade_over_a_natal_loc_in_tam_phuong_lifts_its_stage() {
    List<StageVerdict> v = LifeStageVerdict.of(chart, QaTopic.TaiLoc);

    // base: Liêm Trinh Hóa Lộc in Phúc Đức (tam phương of Tài Bạch) +1 in every stage;
    // tiền vận also has the 26–35 đại hạn over Phúc Đức +1
    assertThat(v).extracting(StageVerdict::score).containsExactly(2, 1, 1);
    assertThat(v)
        .extracting(StageVerdict::level)
        .containsExactly(Level.THUAN, Level.BINH, Level.BINH);
    assertThat(v.getFirst().reasons().getFirst())
        .isEqualTo(
            new Reason(
                "decade_loc",
                1,
                "đại hạn lúc tuổi trẻ đi qua cung Phúc Đức có Liêm Trinh Hóa Lộc",
                ""));
    assertThat(v.get(1).reasons())
        .containsExactly(
            new Reason(
                "loc_on_tam_phuong",
                1,
                "Liêm Trinh Hóa Lộc ở cung Phúc Đức, đối cung của Tài Bạch",
                ""));
  }

  @Test
  void love_triet_weighs_on_the_early_stage_tuan_on_the_later_ones() {
    List<StageVerdict> v = LifeStageVerdict.of(chart, QaTopic.TinhDuyen);

    // base: Lộc in Phúc Đức +1, Hồng Loan (Thiên Di) +1, Đào Hoa (Quan Lộc) +1 = 3;
    // tiền: Triệt −1, đại hạn Phúc Đức with Hóa Lộc +1; trung, hậu: Tuần −1
    assertThat(v).extracting(StageVerdict::score).containsExactly(3, 2, 2);
    assertThat(v.getFirst().reasons())
        .extracting(Reason::code)
        .contains("triet_on_topic")
        .doesNotContain("tuan_on_topic");
    assertThat(v.get(2).reasons())
        .extracting(Reason::code)
        .contains("tuan_on_topic")
        .doesNotContain("triet_on_topic");
  }

  @Test
  void a_decade_on_the_topic_palace_itself_counts_one_point() {
    // Quan Lộc's own đại hạn is 46–55 (trung vận); Quan Lộc's tam phương holds no natal Hóa
    List<StageVerdict> v = LifeStageVerdict.of(chart, QaTopic.SuNghiep);

    StageVerdict trung = v.get(1);
    assertThat(trung.reasons())
        .contains(
            new Reason(
                "decade_on_topic", 1, "đại hạn lúc trung niên đi vào đúng cung Quan Lộc", ""));
  }

  @Test
  void a_stage_without_facts_says_none_plainly() {
    // Vận năm reads Mệnh (Hợi): its tam phương (Tỵ, Mão, Mùi) has no natal Lộc or Kỵ, no Tuần or
    // Triệt; only tiền vận holds Mệnh's own đại hạn (6–15)
    List<StageVerdict> v = LifeStageVerdict.of(chart, QaTopic.VanNam);

    assertThat(v).extracting(StageVerdict::score).containsExactly(1, 0, 0);
    assertThat(v.get(1).reasons()).extracting(Reason::code).containsExactly("none");
    assertThat(v.get(2).reasons().getFirst().factVi())
        .isEqualTo("về già không có sao Hóa nào tác động vào cung Mệnh và tam phương của cung ấy");
  }

  @ParameterizedTest
  @EnumSource(QaTopic.class)
  void every_topic_has_three_stages_at_most_two_reasons_each(QaTopic topic) {
    for (StageVerdict s : LifeStageVerdict.of(chart, topic)) {
      assertThat(s.reasons()).isNotEmpty().hasSizeLessThanOrEqualTo(LifeStageVerdict.MAX_REASONS);
      assertThat(s.level()).isEqualTo(Level.of(s.score()));
    }
  }

  @ParameterizedTest
  @EnumSource(QaTopic.class)
  void stage_facts_name_the_life_stage_never_an_age_span(QaTopic topic) {
    for (StageVerdict v : LifeStageVerdict.of(chart, topic)) {
      assertThat(v.facts())
          .extracting(Reason::factVi)
          .noneMatch(f -> f.matches(".*\\d+\\s*(?:[–-]\\s*\\d+\\s*)?tuổi.*"));
    }
  }

  @Test
  void triet_and_tuan_name_the_stage_they_weigh_on() {
    List<StageVerdict> love = LifeStageVerdict.of(chart, QaTopic.TinhDuyen);

    assertThat(love.getFirst().facts())
        .extracting(Reason::factVi)
        .contains("cung Phu Thê gặp Triệt, nặng ở tuổi trẻ");
    assertThat(love.get(1).facts())
        .extracting(Reason::factVi)
        .contains("cung Phu Thê gặp Tuần, nặng từ trung niên");
  }

  @Test
  void the_stages_are_called_by_their_natural_names() {
    assertThat(Stage.values())
        .extracting(Stage::wordVi)
        .containsExactly("tuổi trẻ", "trung niên", "về già");
  }
}
