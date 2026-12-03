package dev.platform.reading.core.application.qa;

import java.time.Duration;

/**
 * {@code QA_FREE_DAILY_PER_SUBJECT} (0 disables free chat), {@code QA_FREE_GLOBAL_DAILY_CAP},
 * {@code QA_RETRY_WINDOW}, {@code QA_CONSUME_REFUND_GRACE} (how long a reading whose consume call
 * failed waits before its compensating refund, so a consume identity-svc is still committing is
 * refunded rather than reported as never charged) and {@code QA_FREE_MODEL_DAILY_PER_SUBJECT}: the
 * abuse limit on free chats that called a model per subject and per chart and day, counted even
 * when the user is not charged a free chat (a refusal, a knowledge-base answer after a decline).
 */
public record QaSettings(
    int freeDailyPerSubject,
    int freeGlobalDailyCap,
    Duration retryWindow,
    Duration consumeRefundGrace,
    int freeModelDailyPerSubject) {

  public static final Duration DEFAULT_CONSUME_REFUND_GRACE = Duration.ofMinutes(2);
  public static final int DEFAULT_FREE_MODEL_DAILY_PER_SUBJECT = 10;

  public QaSettings(
      int freeDailyPerSubject,
      int freeGlobalDailyCap,
      Duration retryWindow,
      Duration consumeRefundGrace) {
    this(
        freeDailyPerSubject,
        freeGlobalDailyCap,
        retryWindow,
        consumeRefundGrace,
        DEFAULT_FREE_MODEL_DAILY_PER_SUBJECT);
  }

  public QaSettings(int freeDailyPerSubject, int freeGlobalDailyCap, Duration retryWindow) {
    this(freeDailyPerSubject, freeGlobalDailyCap, retryWindow, DEFAULT_CONSUME_REFUND_GRACE);
  }
}
