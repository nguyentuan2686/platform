package dev.platform.reading.tuvi.application.usage;

/** A free tool whose use is counted per Vietnam day. {@code key} is the stored and wire name. */
public enum Feature {
  /** A basic reading served (a lá số cast). */
  CHART("chart"),
  /** A xem số check performed. */
  NUMBER_CHECK("number_check"),
  /** A year view served. */
  YEAR("year"),
  /** A daily "hôm nay" reading served. */
  TODAY("today");

  private final String key;

  Feature(String key) {
    this.key = key;
  }

  public String key() {
    return key;
  }
}
