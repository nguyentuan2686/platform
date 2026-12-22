package dev.platform.reading.tuvi.domain;

import java.util.List;

/**
 * A flow layer (year, month or day): the natal palace on its branch and its Tu Hoa; {@code stars}
 * are the layer's flow stars, each on the natal palace it falls in. The yearly layer has seven: lưu
 * Hồng Loan, Thiên Hỷ, Đào Hoa and the Thái Tuế ring (lưu Thái Tuế, Tang Môn, Bạch Hổ, Điếu Khách).
 * Empty when chart-svc sends none (an older chart-svc, or a monthly or daily layer); an older
 * chart-svc may send only the three love stars.
 */
public record FlowLayer(
    String palaceKey, String branch, String stem, List<Mutagen> mutagens, List<FlowStar> stars) {

  public FlowLayer {
    mutagens = List.copyOf(mutagens);
    stars = stars == null ? List.of() : List.copyOf(stars);
  }

  /** Without flow stars. */
  public FlowLayer(String palaceKey, String branch, String stem, List<Mutagen> mutagens) {
    this(palaceKey, branch, stem, mutagens, List.of());
  }

  /** A star carrying a transformation ({@code Loc, Quyen, Khoa, Ky}) in this layer. */
  public record Mutagen(String star, String mutagen) {}

  /**
   * A flow star ({@code HongLoan}, {@code ThienHy}, {@code DaoHoa}, {@code ThaiTue}, {@code
   * TangMon}, {@code BachHo}, {@code DieuKhach}) on a natal palace.
   */
  public record FlowStar(String star, String palaceKey) {}
}
