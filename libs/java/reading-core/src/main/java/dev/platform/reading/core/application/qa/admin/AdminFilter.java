package dev.platform.reading.core.application.qa.admin;

import java.time.LocalDate;

/**
 * A list request as the controller parsed it: Vietnam days {@code from}..{@code to} (inclusive,
 * null = default), optional topic/source/kind, a free-text {@code q} (null or blank = none), a
 * 1-based {@code page} and a {@code size} (0 = default).
 */
public record AdminFilter(
    LocalDate from,
    LocalDate to,
    String topic,
    AdminSource source,
    AdminKind kind,
    String q,
    int page,
    int size) {}
