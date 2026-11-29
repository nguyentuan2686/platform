package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.StarPlacement;
import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict.StageVerdict;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Reason;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The owner-approved main-star stage table (spec §13): each row cites an approved knowledge record
 * that speaks of timing, and the stages of a topic palace move by it, at most ±2 each.
 */
class MainStarStagesTest {

  final Chart fixture = ChartFixture.load();

  /** The fixture with {@code palace}'s major stars replaced. */
  Chart with(String palace, StarPlacement... major) {
    List<Palace> palaces =
        fixture.palaces().stream()
            .map(
                p ->
                    p.key().equals(palace)
                        ? new Palace(
                            p.key(),
                            p.nameVi(),
                            p.branch(),
                            p.isBody(),
                            p.decade(),
                            List.of(major),
                            p.minor(),
                            p.tuan(),
                            p.triet(),
                            p.adjective())
                        : p)
            .toList();
    return new Chart(
        fixture.cucNameVi(),
        fixture.thanPalace(),
        fixture.tuan(),
        fixture.triet(),
        palaces,
        fixture.lunarBirthYear());
  }

  static StarPlacement star(String key, String vi, String brightness) {
    return new StarPlacement(key, vi, brightness, null);
  }

  @Test
  void thien_dong_mieu_at_tai_bach_starts_low_and_ends_well() {
    List<StageVerdict> before = LifeStageVerdict.of(with("TaiBach"), QaTopic.TaiLoc);
    List<StageVerdict> after =
        LifeStageVerdict.of(
            with("TaiBach", star("ThienDong", "Thiên Đồng", "Mieu")), QaTopic.TaiLoc);

    assertThat(after.get(0).score()).isEqualTo(before.get(0).score() - 1);
    assertThat(after.get(1).score()).isEqualTo(before.get(1).score());
    assertThat(after.get(2).score()).isEqualTo(before.get(2).score() + 2);
    assertThat(after.get(2).facts())
        .contains(
            new Reason(
                "main_star_stage",
                2,
                "Thiên Đồng miếu ở cung Tài Bạch (bắt đầu từ ít, càng về sau càng sung túc)",
                "ThienDong"));
  }

  @Test
  void a_brightness_without_its_own_row_moves_nothing_and_the_generic_row_needs_no_brightness() {
    List<StageVerdict> plain = LifeStageVerdict.of(with("TaiBach"), QaTopic.TaiLoc);

    assertThat(
            LifeStageVerdict.of(
                with("TaiBach", star("ThienDong", "Thiên Đồng", "Vuong")), QaTopic.TaiLoc))
        .extracting(StageVerdict::score)
        .isEqualTo(plain.stream().map(StageVerdict::score).toList());
    assertThat(
            LifeStageVerdict.of(
                with("TaiBach", star("ThienDong", "Thiên Đồng", null)), QaTopic.TaiLoc))
        .extracting(StageVerdict::score)
        .containsExactly(plain.get(0).score() - 1, plain.get(1).score(), plain.get(2).score() + 1);
  }

  @Test
  void main_stars_move_a_stage_by_at_most_two() {
    // Mệnh: Thái Dương hãm, Vũ Khúc vượng, Thiên Đồng đắc each give tiền −1 and hậu +1
    List<StageVerdict> plain = LifeStageVerdict.of(with("Menh"), QaTopic.VanNam);
    List<StageVerdict> three =
        LifeStageVerdict.of(
            with(
                "Menh",
                star("ThaiDuong", "Thái Dương", "Ham"),
                star("VuKhuc", "Vũ Khúc", "Vuong"),
                star("ThienDong", "Thiên Đồng", "Dac")),
            QaTopic.VanNam);

    assertThat(three.get(0).score()).isEqualTo(plain.get(0).score() - 2);
    assertThat(three.get(2).score()).isEqualTo(plain.get(2).score() + 2);
  }

  @Test
  void the_weak_row_thien_co_dac_at_menh_lifts_the_late_stage() {
    List<StageVerdict> plain = LifeStageVerdict.of(with("Menh"), QaTopic.VanNam);

    assertThat(
            LifeStageVerdict.of(with("Menh", star("ThienCo", "Thiên Cơ", "Dac")), QaTopic.VanNam))
        .extracting(StageVerdict::score)
        .containsExactly(plain.get(0).score(), plain.get(1).score(), plain.get(2).score() + 1);
  }

  @Test
  void only_the_topic_palaces_own_stars_count() {
    List<StageVerdict> plain = LifeStageVerdict.of(with("TaiBach"), QaTopic.TinhDuyen);

    assertThat(
            LifeStageVerdict.of(
                with("TaiBach", star("ThienDong", "Thiên Đồng", "Mieu")), QaTopic.TinhDuyen))
        .extracting(StageVerdict::score)
        .isEqualTo(plain.stream().map(StageVerdict::score).toList());
  }

  /** Every row cites an approved record, the 19 approved rows plus the weak one are all there. */
  @Test
  void every_row_cites_an_approved_knowledge_record() throws Exception {
    Map<String, String> status = new HashMap<>();
    try (Stream<Path> files = Files.walk(Path.of("..", "..", "knowledge", "tuvi"))) {
      for (Path f : files.filter(p -> p.toString().endsWith(".jsonl")).toList()) {
        for (String line : Files.readAllLines(f)) {
          if (!line.isBlank()) {
            JsonNode n = JsonMapper.shared().readTree(line);
            status.put(n.get("key").stringValue(), n.get("status").stringValue());
          }
        }
      }
    }
    assertThat(MainStarStages.ROWS).hasSize(20);
    for (MainStarStages.Row row : MainStarStages.ROWS) {
      assertThat(status.get(row.recordKey())).as(row.recordKey()).isEqualTo("approved");
      assertThat(Math.abs(row.tien()) + Math.abs(row.trung()) + Math.abs(row.hau()))
          .as(row.recordKey())
          .isPositive();
    }
  }
}
