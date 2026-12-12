package dev.platform.reading.core.application.qa.admin;

import java.time.Instant;

/** The owner's review of one reading; {@code note} may be null. */
public record Review(Rating rating, String note, Instant reviewedAt) {}
