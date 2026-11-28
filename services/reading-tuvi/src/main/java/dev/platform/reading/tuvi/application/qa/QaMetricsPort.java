package dev.platform.reading.tuvi.application.qa;

/**
 * Q&A counters: one stored first answer per call to {@link #answered} (by {@link AnswerSource}),
 * one accepted question per call to {@link #intent} (by primary intent id, or {@code none}). Labels
 * are fixed ids only, never text.
 */
public interface QaMetricsPort {

  /** Records nothing (tests, or no telemetry). */
  QaMetricsPort NOOP =
      new QaMetricsPort() {
        @Override
        public void answered(AnswerSource source) {}

        @Override
        public void intent(String intentId) {}

        @Override
        public void scope(String scope) {}

        @Override
        public void noMaterial(String topic) {}
      };

  void answered(AnswerSource source);

  void intent(String intentId);

  /** One accepted or scope-refused question by {@code QuestionScope.Scope#wire()}. */
  void scope(String scope);

  /** A question whose knowledge-base lookup found no snippet at all, by topic id. */
  void noMaterial(String topic);
}
