package dev.platform.reading.tuvi.domain.folk;

import java.util.Optional;

/**
 * Folk Kim Lâu by tuổi mụ: {@code tuổiMụ % 9} of 1 is Kim Lâu Thân, 3 Thê, 6 Tử, 8 Lục Súc; any
 * other remainder is not Kim Lâu.
 *
 * <p>By custom a wedding looks at the bride's age and building a house at the head of household's.
 * The system only has the asker's chart, so it computes this for the asker alone; the prompt line
 * says "theo tuổi của con". Never computed for relatives.
 */
public enum KimLau {
  THAN("Kim Lâu Thân", "Than"),
  THE("Kim Lâu Thê", "The"),
  TU("Kim Lâu Tử", "Tu"),
  LUC_SUC("Kim Lâu Lục Súc", "LucSuc");

  private final String vi;
  private final String key;

  KimLau(String vi, String key) {
    this.vi = vi;
    this.key = key;
  }

  public String vi() {
    return vi;
  }

  public String key() {
    return key;
  }

  /** The Kim Lâu of this tuổi mụ, or empty. */
  public static Optional<KimLau> of(int tuoiMu) {
    return switch (Math.floorMod(tuoiMu, 9)) {
      case 1 -> Optional.of(THAN);
      case 3 -> Optional.of(THE);
      case 6 -> Optional.of(TU);
      case 8 -> Optional.of(LUC_SUC);
      default -> Optional.empty();
    };
  }
}
