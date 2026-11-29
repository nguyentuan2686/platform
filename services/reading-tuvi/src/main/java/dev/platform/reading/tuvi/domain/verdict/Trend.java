package dev.platform.reading.tuvi.domain.verdict;

import java.util.List;

/** The shape of a series of scores in time order (life stages, asked years). */
public enum Trend {
  FLAT,
  RISING,
  FALLING,
  /** Lower in the middle than at both ends. */
  DIP,
  /** Higher in the middle than at both ends. */
  PEAK;

  public static Trend of(List<Integer> scores) {
    if (scores.size() < 2 || scores.stream().distinct().count() == 1) {
      return FLAT;
    }
    boolean up = true;
    boolean down = true;
    for (int i = 1; i < scores.size(); i++) {
      up &= scores.get(i) >= scores.get(i - 1);
      down &= scores.get(i) <= scores.get(i - 1);
    }
    if (up) {
      return RISING;
    }
    if (down) {
      return FALLING;
    }
    int ends = Math.max(scores.getFirst(), scores.getLast());
    int inner =
        scores.subList(1, scores.size() - 1).stream()
            .mapToInt(Integer::intValue)
            .max()
            .orElse(ends);
    return inner > ends ? PEAK : DIP;
  }
}
