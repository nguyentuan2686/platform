package dev.platform.identity.adapter.in.schedule;

import dev.platform.identity.application.PageViewUseCase;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Purges old page-view rows every {@code interval} on its own thread (no application-wide
 * scheduling): visitor hashes after 35 days, view counters after 400. A failed run logs one WARN
 * and the next run retries; several replicas may run it (the deletes are idempotent).
 */
public class PageViewRetentionJob implements SmartLifecycle {

  private static final Logger LOG = LoggerFactory.getLogger(PageViewRetentionJob.class);

  static final Duration FIRST_DELAY = Duration.ofMinutes(10);

  private final PageViewUseCase pageViews;
  private final Duration interval;
  private ScheduledExecutorService executor;

  public PageViewRetentionJob(PageViewUseCase pageViews, Duration interval) {
    this.pageViews = pageViews;
    this.interval = interval;
  }

  /** One run; never throws. */
  public void runOnce() {
    try {
      pageViews.purge();
    } catch (RuntimeException e) {
      LOG.warn("page view retention failed: {}", e.getClass().getSimpleName());
    }
  }

  @Override
  public synchronized void start() {
    if (executor != null) {
      return;
    }
    executor =
        Executors.newSingleThreadScheduledExecutor(
            runnable -> {
              Thread thread = new Thread(runnable, "page-view-retention");
              thread.setDaemon(true);
              return thread;
            });
    executor.scheduleWithFixedDelay(
        this::runOnce, FIRST_DELAY.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
  }

  @Override
  public synchronized void stop() {
    if (executor == null) {
      return;
    }
    executor.shutdown();
    try {
      if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
        executor.shutdownNow();
      }
    } catch (InterruptedException e) {
      executor.shutdownNow();
      Thread.currentThread().interrupt();
    }
    executor = null;
  }

  @Override
  public synchronized boolean isRunning() {
    return executor != null;
  }
}
