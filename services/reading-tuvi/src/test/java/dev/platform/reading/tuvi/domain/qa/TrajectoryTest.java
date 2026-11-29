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

  static Trajectory.Point point(Stage s, int from, int to, int raw, Reason... reasons) {
    return new Trajectory.Point(s, from, to, Level.of(raw), raw + 5, List.of(reasons));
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
  void stages_sharing_a_level_are_said_once_and_the_reason_goes_with_its_stage() {
    Trajectory t = Trajectory.of(LifeStageVerdict.of(chart, QaTopic.TaiLoc));

    assertThat(TrajectoryTemplate.sentence(t, CLAUSE))
        .contains(
            "Tài lộc của con về sau có phần chững lại: thuở nhỏ (khoảng 6–35 tuổi) thuận, khá dần"
                + " lên, vì đại hạn 26–35 tuổi đi qua cung Phúc Đức có Liêm Trinh Hóa Lộc; từ trung"
                + " niên về sau (khoảng 36–85 tuổi) ở mức bình, đều đặn.");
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
    Trajectory t =
        new Trajectory(
            QaTopic.VanNam,
            List.of(
                point(Stage.TIEN_VAN, 5, 34, 0),
                point(Stage.TRUNG_VAN, 35, 54, 0),
                point(Stage.HAU_VAN, 55, 84, 0)));

    assertThat(TrajectoryTemplate.sentence(t, CLAUSE))
        .contains("Vận chung của con cả đời đều ở mức bình: đều đặn.");
  }

  @Test
  void rising_dip_and_peak_say_their_shape() {
    Reason r = new Reason("decade_loc", 1, "đại hạn 35–44 tuổi có Hóa Lộc", "");
    assertThat(
            TrajectoryTemplate.sentence(
                new Trajectory(
                    QaTopic.TaiLoc,
                    List.of(
                        point(Stage.TIEN_VAN, 5, 34, -2),
                        point(Stage.TRUNG_VAN, 35, 54, 0),
                        point(Stage.HAU_VAN, 55, 84, 2, r))),
                CLAUSE))
        .get()
        .asString()
        .startsWith("Tài lộc của con càng về sau càng tốt: thuở nhỏ (khoảng 5–34 tuổi) trắc trở,")
        .contains(
            "; trung niên (khoảng 35–54 tuổi) ở mức bình, đều đặn; về già (khoảng 55–84 tuổi)"
                + " thuận, khá dần lên, vì đại hạn 35–44 tuổi có Hóa Lộc.");
    assertThat(
            TrajectoryTemplate.sentence(
                new Trajectory(
                    QaTopic.SuNghiep,
                    List.of(
                        point(Stage.TIEN_VAN, 5, 34, 0),
                        point(Stage.TRUNG_VAN, 35, 54, -2),
                        point(Stage.HAU_VAN, 55, 84, 0))),
                CLAUSE))
        .get()
        .asString()
        .startsWith("Sự nghiệp của con giữa đời có lúc chững lại rồi tốt lên: ");
    assertThat(
            TrajectoryTemplate.sentence(
                new Trajectory(
                    QaTopic.SuNghiep,
                    List.of(
                        point(Stage.TIEN_VAN, 5, 34, 0),
                        point(Stage.TRUNG_VAN, 35, 54, 2),
                        point(Stage.HAU_VAN, 55, 84, 0))),
                CLAUSE))
        .get()
        .asString()
        .startsWith("Sự nghiệp của con giữa đời là lúc tốt nhất: ");
  }

  @Test
  void a_whole_life_sentence_never_gives_a_fact_of_one_stage_only() {
    Reason early = new Reason("decade_on_topic", 1, "đại hạn 5–14 tuổi đi vào đúng cung Mệnh", "");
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
  void every_topic_says_one_sentence_without_repeats(QaTopic topic) {
    Trajectory t = Trajectory.of(LifeStageVerdict.of(chart, topic));

    String s = TrajectoryTemplate.sentence(t, CLAUSE).orElseThrow();
    assertThat(s).endsWith(".").doesNotContain("không có sao Hóa", ". ");
    assertThat(SentenceDedup.text(s)).isEqualTo(s);
  }
}
