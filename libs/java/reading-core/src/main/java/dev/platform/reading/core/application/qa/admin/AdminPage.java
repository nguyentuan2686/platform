package dev.platform.reading.core.application.qa.admin;

import java.time.LocalDate;
import java.util.List;

/**
 * One page of the list. {@code from}/{@code to} are the window applied; {@code search} is null
 * without {@code q}, else how many readings were scanned (at most {@code limit}) and whether the
 * window held more than that ({@code total} then counts the matches among the scanned only).
 */
public record AdminPage(
    List<AdminItem> items,
    LocalDate from,
    LocalDate to,
    int page,
    int size,
    int total,
    boolean hasMore,
    Search search) {

  public record Search(int scanned, int limit, boolean truncated) {}
}
