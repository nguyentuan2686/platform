package dev.platform.reading.core.application.qa;

import java.time.Duration;

/**
 * {@code QA_FREE_DAILY_PER_SUBJECT} (0 disables free chat), {@code QA_FREE_GLOBAL_DAILY_CAP},
 * {@code QA_RETRY_WINDOW}, {@code QA_CONSUME_REFUND_GRACE} (how long a reading whose consume call
 * failed waits before its compensating refund, so a consume identity-svc is still committing is
 * refunded rather than reported as never charged), {@code QA_FREE_MODEL_DAILY_PER_SUBJECT}: the
 * abuse limit on free chats that called a model per subject and per chart and day, counted even
 * when the user is not charged a free chat (a refusal, a knowledge-base answer after a decline),
 * and {@code QA_FREE_FIRST_DAY}: the free chats of a subject's first day, when neither the subject
 * nor the chart had one on an earlier day (owner 2026-12-11: 3 on the first day, then 1 a day,
 * never carried over). It defaults to the daily limit (no first-day bonus).
 */
public record QaSettings(
    int freeDailyPerSubject,
    int freeGlobalDailyCap,
    Duration retryWindow,
    Duration consumeRefundGrace,
    int freeModelDailyPerSubject,
    int freeFirstDay) {

  public static final Duration DEFAULT_CONSUME_REFUND_GRACE = Duration.ofMinutes(2);
  public static final int DEFAULT_FREE_MODEL_DAILY_PER_SUBJECT = 10;

  public QaSettings(
      int freeDailyPerSubject,
      int freeGlobalDailyCap,
      Duration retryWindow,
      Duration consumeRefundGrace,
      int freeModelDailyPerSubject) {
    this(
        freeDailyPerSubject,
        freeGlobalDailyCap,
        retryWindow,
        consumeRefundGrace,
        freeModelDailyPerSubject,
        freeDailyPerSubject);
  }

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

  /**
   * Today's free chats: the first-day amount while neither the subject nor the chart was used on an
   * earlier day, else the daily one. A disabled free chat (daily 0) stays disabled.
   */
  public int freeLimit(boolean usedBefore) {
    if (freeDailyPerSubject == 0) {
      return 0;
    }
    return usedBefore ? freeDailyPerSubject : Math.max(freeFirstDay, freeDailyPerSubject);
  }
}
