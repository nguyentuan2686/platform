package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.adapter.out.chart.ChartMapper;
import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.FlowLayer.FlowStar;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lưu Thái Tuế ring (紫微斗數全書 卷二 安身命例, 安丧门白虎吊客官府四飞星诀): Thái Tuế on the year's branch, Tang Môn +2,
 * Bạch Hổ +8 (opposite Tang Môn), Điếu Khách +10 (−2). Palace names come from chart-fixture.json:
 * Tý Phụ Mẫu, Dần Điền Trạch, Mão Quan Lộc, Thìn Nô Bộc, Tỵ Thiên Di, Ngọ Tật Ách, Mùi Tài Bạch,
 * Thân Tử Tức, Dậu Phu Thê.
 */
class ThaiTueLinesTest {

  private final Chart chart = ChartFixture.load();

  /** 2027 Mùi: Thái Tuế Mùi, Tang Môn Dậu, Bạch Hổ Mão, Điếu Khách Tỵ. */
  private static FlowLayer mui2027() {
    return new FlowLayer(
        "TaiBach",
        "Wei",
        "Ding",
        List.of(),
        List.of(
            new FlowStar("HongLoan", "TuTuc"),
            new FlowStar("ThienHy", "DienTrach"),
            new FlowStar("DaoHoa", "PhuMau"),
            new FlowStar("ThaiTue", "TaiBach"),
            new FlowStar("TangMon", "PhuThe"),
            new FlowStar("BachHo", "QuanLoc"),
            new FlowStar("DieuKhach", "ThienDi")));
  }

  @Test
  void the_2027_line_names_the_four_palaces_of_the_ring() {
    assertThat(ThaiTueLines.line(chart, mui2027(), 2027))
        .contains(
            "THÁI TUẾ NĂM 2027: lưu Thái Tuế ở cung Tài Bạch, lưu Tang Môn ở cung Phu Thê,"
                + " lưu Bạch Hổ ở cung Quan Lộc, lưu Điếu Khách ở cung Thiên Di.");
    assertThat(ThaiTueLines.HEADER).isEqualTo("THÁI TUẾ NĂM");
  }

  /** daily-fixture.json is a Bính Ngọ (2026) yearly layer with chart-svc's seven lưu stars. */
  @Test
  void the_daily_fixture_yearly_layer_places_the_ring_from_its_branch() throws IOException {
    FlowLayer yearly = ChartMapper.daily(resource("/daily-fixture.json")).yearly();

    assertThat(yearly.stars()).hasSize(7);
    assertThat(ThaiTueLines.placed(yearly))
        .containsExactly(
            new ThaiTueLines.Placed("ThaiTue", "Thái Tuế", "TatAch"),
            new ThaiTueLines.Placed("TangMon", "Tang Môn", "TuTuc"),
            new ThaiTueLines.Placed("BachHo", "Bạch Hổ", "DienTrach"),
            new ThaiTueLines.Placed("DieuKhach", "Điếu Khách", "NoBoc"));
    assertThat(ThaiTueLines.line(chart, yearly, 2026))
        .contains(
            "THÁI TUẾ NĂM 2026: lưu Thái Tuế ở cung Tật Ách, lưu Tang Môn ở cung Tử Tức,"
                + " lưu Bạch Hổ ở cung Điền Trạch, lưu Điếu Khách ở cung Nô Bộc.");
  }

  @Test
  void placed_keeps_the_ring_order_whatever_order_chart_svc_sends() {
    FlowLayer shuffled =
        new FlowLayer(
            "TaiBach",
            "Wei",
            "Ding",
            List.of(),
            List.of(
                new FlowStar("DieuKhach", "ThienDi"),
                new FlowStar("HongLoan", "TuTuc"),
                new FlowStar("BachHo", "QuanLoc"),
                new FlowStar("ThaiTue", "TaiBach"),
                new FlowStar("TangMon", "PhuThe")));
    assertThat(ThaiTueLines.placed(shuffled))
        .extracting(ThaiTueLines.Placed::star)
        .containsExactly("ThaiTue", "TangMon", "BachHo", "DieuKhach");
  }

  /** An older chart-svc sends only the love stars (or none): no line. */
  @Test
  void a_layer_without_thai_tue_has_no_line() {
    FlowLayer loveOnly =
        new FlowLayer(
            "TaiBach",
            "Wei",
            "Ding",
            List.of(),
            List.of(new FlowStar("HongLoan", "TuTuc"), new FlowStar("ThienHy", "DienTrach")));
    assertThat(ThaiTueLines.line(chart, loveOnly, 2027)).isEmpty();
    assertThat(ThaiTueLines.placed(loveOnly)).isEmpty();
    assertThat(ThaiTueLines.line(chart, new FlowLayer("TaiBach", "Wei", "Ding", List.of()), 2027))
        .isEmpty();
  }

  @Test
  void a_year_of_zero_or_less_has_no_line() {
    assertThat(ThaiTueLines.line(chart, mui2027(), 0)).isEmpty();
    assertThat(ThaiTueLines.line(chart, mui2027(), -1)).isEmpty();
  }

  @Test
  void luu_knowledge_key() {
    assertThat(KnowledgeKey.luu("ThaiTue").value()).isEqualTo("tuvi:luu=ThaiTue");
  }

  /**
   * Every ring star has one approved {@code tuvi:luu=<Star>} doctrine record, topic van-han, cited
   * from 安身命例 (the ring's placement rule) plus the passage on the star; no scare words.
   */
  @Test
  void each_ring_star_has_an_approved_doctrine_record() throws IOException {
    Path file = Path.of("..", "..", "knowledge", "tuvi", "doctrine", "luu-thaitue.vi.jsonl");
    List<JsonNode> records = new ArrayList<>();
    for (String line : Files.readAllLines(file)) {
      if (!line.isBlank()) {
        records.add(JsonMapper.shared().readTree(line));
      }
    }
    assertThat(records)
        .extracting(r -> r.get("key").stringValue())
        .containsExactly(
            KnowledgeKey.luu("ThaiTue").value(),
            KnowledgeKey.luu("TangMon").value(),
            KnowledgeKey.luu("BachHo").value(),
            KnowledgeKey.luu("DieuKhach").value());
    for (JsonNode r : records) {
      String key = r.get("key").stringValue();
      String content = r.get("content").stringValue().toLowerCase(java.util.Locale.ROOT);
      assertThat(r.get("status").stringValue()).as(key).isEqualTo("approved");
      assertThat(r.get("topic").stringValue()).as(key).isEqualTo("van-han");
      assertThat(r.get("source_ref").stringValue())
          .as(key)
          .startsWith("derived:ziwei-quanshu:juan2:");
      assertThat(r.get("source_ref").stringValue()).as(key).contains("juan2:安身命例");
      assertThat(content).as(key).doesNotContain("tai nạn", "chết", "hạn nặng");
    }
  }

  private static JsonNode resource(String name) throws IOException {
    try (InputStream in = ThaiTueLinesTest.class.getResourceAsStream(name)) {
      return JsonMapper.shared().readTree(in);
    }
  }
}
