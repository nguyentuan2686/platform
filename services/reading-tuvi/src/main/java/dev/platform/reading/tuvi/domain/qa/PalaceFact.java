package dev.platform.reading.tuvi.domain.qa;

import java.util.List;

/**
 * Vietnamese facts of one palace as sent to the model (no ids, no birth data): its major stars and
 * the minor stars that carry a natal Hóa ({@code mutagenMinors}, e.g. {@code Văn Khúc (Hóa Kỵ)};
 * eval 2026-12-08: without them the model met "Hóa Kỵ ở Mệnh" only in a passage and stated it
 * without ground).
 */
public record PalaceFact(
    String palaceNameVi,
    List<String> stars,
    boolean tuan,
    boolean triet,
    List<String> mutagenMinors) {

  public PalaceFact {
    stars = List.copyOf(stars);
    mutagenMinors = mutagenMinors == null ? List.of() : List.copyOf(mutagenMinors);
  }

  /** Major stars only. */
  public PalaceFact(String palaceNameVi, List<String> stars, boolean tuan, boolean triet) {
    this(palaceNameVi, stars, tuan, triet, List.of());
  }
}
