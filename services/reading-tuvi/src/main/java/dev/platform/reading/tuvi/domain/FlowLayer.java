package dev.platform.reading.tuvi.domain;

import java.util.List;

/**
 * A flow layer (year, month or day): the natal palace on its branch and its Tu Hoa; {@code stars}
 * are the layer's flow stars (lưu Hồng Loan, lưu Thiên Hỷ, lưu Đào Hoa on the yearly layer), each
 * on the natal palace it falls in; empty when chart-svc sends none (an older chart-svc, or a
 * monthly or daily layer).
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

  /** A flow star ({@code HongLoan}, {@code ThienHy}, {@code DaoHoa}) on a natal palace. */
  public record FlowStar(String star, String palaceKey) {}
}
