package dev.platform.reading.core.application.qa.admin;

import java.time.Instant;

/**
 * The SQL part of a list filter: readings created in {@code [from, to)}; {@code topic}, {@code
 * source} and {@code kind} are null when not filtered; {@code unanswered} keeps only readings now
 * PENDING, RETRYING, FAILED or REFUND_PENDING.
 */
public record AdminCriteria(
    Instant from,
    Instant to,
    String topic,
    AdminSource source,
    AdminKind kind,
    boolean unanswered) {

  public AdminCriteria(Instant from, Instant to, String topic, AdminSource source, AdminKind kind) {
    this(from, to, topic, source, kind, false);
  }
}
