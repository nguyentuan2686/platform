package dev.platform.reading.core.application.qa.admin;

import java.time.LocalDate;

/**
 * A list request as the controller parsed it: Vietnam days {@code from}..{@code to} (inclusive,
 * null = default), optional topic/source/kind, a free-text {@code q} (null or blank = none), a
 * 1-based {@code page}, a {@code size} (0 = default) and {@code unanswered} (only readings now
 * PENDING, RETRYING, FAILED or REFUND_PENDING).
 */
public record AdminFilter(
    LocalDate from,
    LocalDate to,
    String topic,
    AdminSource source,
    AdminKind kind,
    String q,
    int page,
    int size,
    boolean unanswered) {

  public AdminFilter(
      LocalDate from,
      LocalDate to,
      String topic,
      AdminSource source,
      AdminKind kind,
      String q,
      int page,
      int size) {
    this(from, to, topic, source, kind, q, page, size, false);
  }
}
