package dev.platform.reading.core.application.qa.admin;

import java.util.Map;

/**
 * Raw aggregates of one window: counts by source (absent = 0) and model-answer latencies in ms
 * (null when there is none).
 */
public record AdminWindowRow(
    Map<AdminSource, Integer> bySource, Long avgLatencyMs, Long p95LatencyMs) {}
