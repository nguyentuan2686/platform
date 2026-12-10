package dev.platform.llm.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class InMemoryLlmUsageTest {

  final InMemoryLlmUsage usage = new InMemoryLlmUsage();
  final LocalDate day = LocalDate.of(2026, 12, 10);

  @Test
  void counts_attempts_per_provider_and_day() {
    usage.recordAttempt("groq", day);
    usage.recordAttempt("groq", day);
    usage.recordAttempt("gemini", day);

    assertThat(usage.requestsOn("groq", day)).isEqualTo(2);
    assertThat(usage.requestsOn("gemini", day)).isEqualTo(1);
    assertThat(usage.requestsOn("groq", day.plusDays(1))).isZero();
  }

  @Test
  void sums_spend_over_the_month_only() {
    usage.recordAttempt("claude", day);
    usage.recordTokens("claude", day, 10, 5, 300);
    usage.recordTokens("claude", day.withDayOfMonth(1), 10, 5, 200);
    usage.recordTokens("claude", day.plusMonths(1), 10, 5, 999);
    usage.recordTokens("groq", day, 10, 5, 7);

    assertThat(usage.spendMicroUsd("claude", YearMonth.of(2026, 12))).isEqualTo(500);
    assertThat(usage.requestsOn("claude", day)).isEqualTo(1);
  }

  @Test
  void exhaustion_keeps_the_later_instant() {
    Instant later = Instant.parse("2026-12-10T12:00:00Z");
    assertThat(usage.exhaustedUntil("groq")).isEmpty();

    usage.markExhausted("groq", later);
    usage.markExhausted("groq", later.minusSeconds(60));

    assertThat(usage.exhaustedUntil("groq")).contains(later);
  }
}
