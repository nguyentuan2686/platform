package dev.platform.reading.core.application.qa.admin;

import java.time.Instant;

/**
 * The SQL part of a list filter: readings created in {@code [from, to)}; {@code topic}, {@code
 * source} and {@code kind} are null when not filtered.
 */
public record AdminCriteria(
    Instant from, Instant to, String topic, AdminSource source, AdminKind kind) {}
