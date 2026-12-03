package dev.platform.reading.core.application.llm;

/**
 * Counters of the LLM path for the daily report (Prometheus, never logs): every provider call by
 * outcome, every provider skipped by reason, tokens and paid cost, and every Q&amp;A result.
 * Provider ids and fixed outcome words only: never a question, answer or user.
 */
public interface LlmMetricsPort {

  /** {@code outcome}: ok, rate_limited, refused, truncated, error. */
  void call(String provider, String outcome);

  /** {@code reason}: exhausted (backing off after a 429), daily_limit, budget. */
  void skip(String provider, String reason);

  void tokens(String provider, int input, int output, long costMicroUsd);

  /**
   * {@code result}: answered, khong_du_tu_lieu, ngoai_pham_vi, filter_rejected,
   * all_providers_exhausted ({@code provider} "none" when no provider answered).
   */
  void answer(String provider, String result);

  /** Records nothing (tests, and the gateway constructors without metrics). */
  LlmMetricsPort NONE =
      new LlmMetricsPort() {
        @Override
        public void call(String provider, String outcome) {}

        @Override
        public void skip(String provider, String reason) {}

        @Override
        public void tokens(String provider, int input, int output, long costMicroUsd) {}

        @Override
        public void answer(String provider, String result) {}
      };
}
