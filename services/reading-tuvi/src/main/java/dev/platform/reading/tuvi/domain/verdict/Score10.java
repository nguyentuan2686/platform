package dev.platform.reading.tuvi.domain.verdict;

/**
 * A computed point total on the 0–10 scale shown to the model and used for trends: 5 is the middle
 * of bình, and the level bands of the point table land on 0–1 nhiều trắc trở, 2–3 trắc trở, 4–6
 * bình, 7–8 thuận, 9–10 rất thuận.
 */
public final class Score10 {

  private Score10() {}

  public static int of(int raw) {
    return Math.max(0, Math.min(10, raw + 5));
  }
}
