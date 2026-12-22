package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KeyCatalog;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The book's lưu Thái Tuế ring of a flow year, read from the yearly layer's flow stars (chart-svc
 * places them; 紫微斗數全書 卷二 安身命例, 安丧门白虎吊客官府四飞星诀): Thái Tuế on the year's branch, Tang Môn two ahead,
 * Bạch Hổ opposite Tang Môn, Điếu Khách two behind. This is tử vi doctrine, not the folk age omens,
 * so it is not behind the folk gate. Only palace names, never an age.
 */
public final class ThaiTueLines {

  /** Opens the prompt line: {@code THÁI TUẾ NĂM <year>: ...}. */
  public static final String HEADER = "THÁI TUẾ NĂM";

  /** Ring stars in their order. */
  private static final List<String> RING = KeyCatalog.LUU_THAI_TUE;

  private static final Map<String, String> VI =
      Map.of(
          "ThaiTue", "Thái Tuế",
          "TangMon", "Tang Môn",
          "BachHo", "Bạch Hổ",
          "DieuKhach", "Điếu Khách");

  private ThaiTueLines() {}

  /** A ring star on a natal palace. */
  public record Placed(String star, String starVi, String palaceKey) {}

  /** The ring stars the layer carries, in ring order; empty from an older chart-svc. */
  public static List<Placed> placed(FlowLayer yearly) {
    return RING.stream()
        .flatMap(
            star ->
                yearly.stars().stream()
                    .filter(s -> s.star().equals(star))
                    .findFirst()
                    .map(s -> new Placed(star, VI.get(star), s.palaceKey()))
                    .stream())
        .toList();
  }

  /**
   * {@code THÁI TUẾ NĂM 2027: lưu Thái Tuế ở cung Tài Bạch, lưu Tang Môn ở cung ...}; empty when
   * the layer has no {@code ThaiTue} (older chart-svc) or {@code year <= 0}.
   */
  public static Optional<String> line(Chart chart, FlowLayer yearly, int year) {
    List<Placed> ring = placed(yearly);
    if (year <= 0 || ring.isEmpty() || !ring.getFirst().star().equals("ThaiTue")) {
      return Optional.empty();
    }
    StringBuilder sb = new StringBuilder(HEADER).append(' ').append(year).append(": ");
    for (int i = 0; i < ring.size(); i++) {
      Placed p = ring.get(i);
      if (i > 0) {
        sb.append(", ");
      }
      sb.append("lưu ")
          .append(p.starVi())
          .append(" ở cung ")
          .append(chart.palace(p.palaceKey()).nameVi());
    }
    return Optional.of(sb.append('.').toString());
  }
}
