package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict.Stage;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Reason;
import dev.platform.reading.tuvi.domain.verdict.SentenceDedup;
import dev.platform.reading.tuvi.domain.verdict.Trend;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Fixture as in {@link LifeStageVerdictTest}; the outcome clauses are stand-ins per level. */
class TrajectoryTest {

  final Chart chart = ChartFixture.load();

  static final Map<Level, String> CLAUSES =
      Map.of(
          Level.RAT_THUAN, "Dư dả lắm.",
          Level.THUAN, "Khá dần lên.",
          Level.BINH, "Đều đặn.",
          Level.TRAC_TRO, "Hơi chật vật.",
          Level.NHIEU_TRAC_TRO, "Chật vật nhiều.");
  static final Function<Level, Optional<String>> CLAUSE = l -> Optional.of(CLAUSES.get(l));

  static final String AGE = ".*\\d+\\s*(?:[–-]\\s*\\d+\\s*)?tuổi.*";

  static Trajectory.Point point(Stage s, int from, int to, int raw, Reason... reasons) {
    return new Trajectory.Point(s, from, to, Level.of(raw), Math.max(0, raw + 5), List.of(reasons));
  }

  static Trajectory three(QaTopic topic, int tien, int trung, int hau) {
    return new Trajectory(
        topic,
        List.of(
            point(Stage.TIEN_VAN, 5, 34, tien),
            point(Stage.TRUNG_VAN, 35, 54, trung),
            point(Stage.HAU_VAN, 55, 84, hau)));
  }

  @Test
  void scores_are_on_the_zero_to_ten_scale_with_an_overall_and_the_trend() {
    Trajectory t = Trajectory.of(LifeStageVerdict.of(chart, QaTopic.TaiLoc));

    // raw 2, 1, 1
    assertThat(t.points()).extracting(Trajectory.Point::score).containsExactly(7, 6, 6);
    assertThat(t.overall()).isEqualTo(6);
    assertThat(t.trend()).isEqualTo(Trend.FALLING);
  }

  @Test
  void stages_sharing_a_level_are_said_once_by_their_life_stage_and_the_reason_goes_with_it() {
    Trajectory t = Trajectory.of(LifeStageVerdict.of(chart, QaTopic.TaiLoc));

    assertThat(TrajectoryTemplate.sentence(t, CLAUSE))
        .contains(
            "Tài lộc của con về sau có phần chững lại: tuổi trẻ thuận, khá dần lên, vì đại hạn"
                + " lúc tuổi trẻ đi qua cung Phúc Đức có Liêm Trinh Hóa Lộc; từ trung niên về sau"
                + " ở mức bình, đều đặn.");
  }

  @Test
  void one_level_all_life_is_one_plain_sentence_with_the_shared_reason() {
    // tình duyên: thuận in all three stages (raw 3, 2, 2)
    Trajectory t = Trajectory.of(LifeStageVerdict.of(chart, QaTopic.TinhDuyen));

    assertThat(TrajectoryTemplate.sentence(t, CLAUSE))
        .contains(
            "Tình duyên của con cả đời đều ở mức thuận: khá dần lên, vì Liêm Trinh Hóa Lộc ở"
                + " cung Phúc Đức, tam hợp với Phu Thê.");
  }

  @Test
  void without_facts_the_sentence_has_no_reason_and_never_says_no_star() {
    assertThat(TrajectoryTemplate.sentence(three(QaTopic.VanNam, 0, 0, 0), CLAUSE))
        .contains("Vận chung của con cả đời đều ở mức bình: đều đặn.");
  }

  @Test
  void rising_dip_and_peak_say_their_shape_and_a_bad_stage_says_its_han() {
    Reason r = new Reason("decade_loc", 1, "đại hạn lúc về già có Hóa Lộc", "");
    assertThat(
            TrajectoryTemplate.sentence(
                new Trajectory(
                    QaTopic.TaiLoc,
                    List.of(
                        point(Stage.TIEN_VAN, 5, 34, -2),
                        point(Stage.TRUNG_VAN, 35, 54, 0),
                        point(Stage.HAU_VAN, 55, 84, 2, r))),
                CLAUSE))
        .contains(
            "Tài lộc của con càng về sau càng tốt: tuổi trẻ có thể gặp hạn nhẹ, hơi chật vật;"
                + " trung niên ở mức bình, đều đặn; về già thuận, khá dần lên, vì đại hạn lúc về"
                + " già có Hóa Lộc.");
    assertThat(TrajectoryTemplate.sentence(three(QaTopic.SuNghiep, 0, -3, 0), CLAUSE))
        .contains(
            "Sự nghiệp của con giữa đời có lúc chững lại rồi tốt lên: tuổi trẻ ở mức bình, đều"
                + " đặn; trung niên có thể gặp hạn trung bình, hơi chật vật; về già ở mức bình,"
                + " đều đặn.");
    assertThat(TrajectoryTemplate.sentence(three(QaTopic.SuNghiep, 0, 2, 0), CLAUSE))
        .get()
        .asString()
        .startsWith("Sự nghiệp của con giữa đời là lúc tốt nhất: ");
  }

  @Test
  void a_heavy_han_says_nang_and_stages_of_one_level_but_different_han_are_said_apart() {
    assertThat(TrajectoryTemplate.sentence(three(QaTopic.SucKhoe, 0, -2, -3), CLAUSE))
        .get()
        .asString()
        .contains("trung niên có thể gặp hạn nhẹ, hơi chật vật; về già có thể gặp hạn trung bình");
    assertThat(TrajectoryTemplate.sentence(three(QaTopic.SucKhoe, 1, 0, -5), CLAUSE))
        .get()
        .asString()
        .endsWith("; về già có thể gặp hạn khá nặng, chật vật nhiều.");
    assertThat(TrajectoryTemplate.sentence(three(QaTopic.SucKhoe, -2, -2, -2), CLAUSE))
        .contains("Sức khỏe của con cả đời có phần trắc trở, có thể gặp hạn nhẹ: hơi chật vật.");
  }

  @Test
  void what_the_wording_must_and_must_not_say_follows_the_han() {
    Trajectory heavy = three(QaTopic.SucKhoe, 1, 0, -5);
    assertThat(heavy.heavyHan()).isTrue();
    assertThat(heavy.mustSay()).containsExactly("bình", "hạn khá nặng");
    assertThat(heavy.mustNotSay())
        .containsExactlyInAnyOrder("hạn nhẹ", "hạn trung bình", "vượt qua");

    Trajectory calm = three(QaTopic.SucKhoe, 1, 0, 2);
    assertThat(calm.heavyHan()).isFalse();
    assertThat(calm.mustSay()).containsExactly("bình", "thuận");
    assertThat(calm.mustNotSay())
        .containsExactlyInAnyOrder(
            "gặp hạn", "hạn nhẹ", "hạn trung bình", "hạn khá nặng", "vượt qua");
  }

  @Test
  void only_a_heavy_han_brings_the_approved_way_past_it() {
    Function<QaTopic, Optional<String>> kb =
        topic -> Optional.of("Nếu vượt qua được thì con vững hơn. ");

    assertThat(TrajectoryTemplate.overcome(three(QaTopic.SucKhoe, 1, 0, -4), kb))
        .contains("Nếu vượt qua được thì con vững hơn.");
    assertThat(TrajectoryTemplate.overcome(three(QaTopic.SucKhoe, 1, -3, -2), kb)).isEmpty();
    assertThat(TrajectoryTemplate.overcome(three(QaTopic.SucKhoe, 1, 0, -4), x -> Optional.empty()))
        .isEmpty();
  }

  @Test
  void the_facts_for_the_model_name_life_stages_and_han_never_ages() {
    List<String> lines = three(QaTopic.SucKhoe, 1, -3, -5).factLines();

    assertThat(lines)
        .startsWith(
            "tuổi trẻ: 6/10, bình",
            "trung niên: 2/10, trắc trở, có thể gặp hạn trung bình",
            "về già: 0/10, nhiều trắc trở, có thể gặp hạn khá nặng");
    assertThat(lines).noneMatch(l -> l.matches(AGE));
  }

  @Test
  void a_whole_life_sentence_never_gives_a_fact_of_one_stage_only() {
    Reason early =
        new Reason("decade_on_topic", 1, "đại hạn lúc tuổi trẻ đi vào đúng cung Mệnh", "");
    Trajectory t =
        new Trajectory(
            QaTopic.VanNam,
            List.of(
                point(Stage.TIEN_VAN, 5, 34, 1, early),
                point(Stage.TRUNG_VAN, 35, 54, 0),
                point(Stage.HAU_VAN, 55, 84, 0)));

    assertThat(TrajectoryTemplate.sentence(t, CLAUSE))
        .contains("Vận chung của con cả đời đều ở mức bình: đều đặn.");
  }

  @Test
  void a_missing_outcome_clause_means_no_sentence() {
    Trajectory t = Trajectory.of(LifeStageVerdict.of(chart, QaTopic.TaiLoc));

    assertThat(TrajectoryTemplate.sentence(t, l -> Optional.empty())).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(QaTopic.class)
  void every_topic_says_one_sentence_without_repeats_or_ages(QaTopic topic) {
    Trajectory t = Trajectory.of(LifeStageVerdict.of(chart, topic));

    String s = TrajectoryTemplate.sentence(t, CLAUSE).orElseThrow();
    assertThat(s).endsWith(".").doesNotContain("không có sao Hóa", ". ").doesNotMatch(AGE);
    assertThat(SentenceDedup.text(s)).isEqualTo(s);
    assertThat(t.factLines()).noneMatch(l -> l.matches(AGE));
  }
}
