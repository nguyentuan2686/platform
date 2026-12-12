package dev.platform.llm.adapter.out.persistence;

import dev.platform.llm.application.LlmUsagePort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Usage state in this process only: for a service without a database and a single replica. Lost on
 * restart, so a paid budget restarts with it; services with a database use {@link JdbcLlmUsage}.
 */
public final class InMemoryLlmUsage implements LlmUsagePort {

  private record Day(String provider, LocalDate day) {}

  private record Totals(int requests, long costMicroUsd) {}

  private final Map<Day, Totals> days = new ConcurrentHashMap<>();
  private final Map<String, Instant> exhausted = new ConcurrentHashMap<>();

  @Override
  public int requestsOn(String provider, LocalDate utcDay) {
    Totals t = days.get(new Day(provider, utcDay));
    return t == null ? 0 : t.requests();
  }

  @Override
  public void recordAttempt(String provider, LocalDate utcDay) {
    days.merge(
        new Day(provider, utcDay),
        new Totals(1, 0),
        (a, b) -> new Totals(a.requests() + 1, a.costMicroUsd()));
  }

  @Override
  public void recordTokens(
      String provider, LocalDate utcDay, int prompt, int completion, long costMicroUsd) {
    days.merge(
        new Day(provider, utcDay),
        new Totals(0, costMicroUsd),
        (a, b) -> new Totals(a.requests(), a.costMicroUsd() + costMicroUsd));
  }

  @Override
  public long spendMicroUsd(String provider, YearMonth utcMonth) {
    return days.entrySet().stream()
        .filter(
            e ->
                e.getKey().provider().equals(provider)
                    && YearMonth.from(e.getKey().day()).equals(utcMonth))
        .mapToLong(e -> e.getValue().costMicroUsd())
        .sum();
  }

  @Override
  public void markExhausted(String provider, Instant until) {
    exhausted.merge(provider, until, (a, b) -> a.isAfter(b) ? a : b);
  }

  @Override
  public Optional<Instant> exhaustedUntil(String provider) {
    return Optional.ofNullable(exhausted.get(provider));
  }
}
