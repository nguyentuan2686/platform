package dev.platform.reading.core.application.qa.admin;

import java.util.Map;

/** The admin header: today (Vietnam day) and the last 7 days. */
public record AdminStats(Window today, Window week) {

  /**
   * Counts by source (every source present, 0 when none); {@code refusalRate} refused / total (0
   * when empty); latencies in ms from a question stored to its model answer stored (null when no
   * model answer in the window).
   */
  public record Window(
      Map<AdminSource, Integer> bySource,
      int total,
      double refusalRate,
      Long avgLatencyMs,
      Long p95LatencyMs) {}
}
