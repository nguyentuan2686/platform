package dev.platform.reading.tuvi.domain.folk;

/**
 * The twelve earthly branches (địa chi), indexed {@code Tý(0) … Hợi(11)}.
 *
 * <p>The branch of lunar year {@code y} is {@code floorMod(y − 4, 12)}: 1994 is Tuất, 2027 is Mùi.
 * Chart keys are the pinyin names chart-svc uses ({@code Zi … Hai}).
 */
public enum Chi {
  TY("Tý", "Zi"),
  SUU("Sửu", "Chou"),
  DAN("Dần", "Yin"),
  MAO("Mão", "Mao"),
  THIN("Thìn", "Chen"),
  TI("Tỵ", "Si"),
  NGO("Ngọ", "Wu"),
  MUI("Mùi", "Wei"),
  THAN("Thân", "Shen"),
  DAU("Dậu", "You"),
  TUAT("Tuất", "Xu"),
  HOI("Hợi", "Hai");

  private final String vi;
  private final String chartKey;

  Chi(String vi, String chartKey) {
    this.vi = vi;
    this.chartKey = chartKey;
  }

  /** Vietnamese name, e.g. "Tuất". */
  public String vi() {
    return vi;
  }

  /** Branch of the lunar year {@code y}: {@code floorMod(y − 4, 12)}. */
  public static Chi ofLunarYear(int y) {
    return values()[Math.floorMod(y - 4, 12)];
  }

  /**
   * Branch for a chart-svc key ({@code Zi, Chou, Yin, Mao, Chen, Si, Wu, Wei, Shen, You, Xu, Hai}).
   *
   * @throws IllegalArgumentException for an unknown or null key
   */
  public static Chi ofChartKey(String key) {
    for (Chi c : values()) {
      if (c.chartKey.equals(key)) {
        return c;
      }
    }
    throw new IllegalArgumentException("unknown branch key: " + key);
  }
}
