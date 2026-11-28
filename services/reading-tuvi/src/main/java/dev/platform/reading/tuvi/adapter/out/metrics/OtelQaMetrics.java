package dev.platform.reading.tuvi.adapter.out.metrics;

import dev.platform.reading.tuvi.application.qa.AnswerSource;
import dev.platform.reading.tuvi.application.qa.QaMetricsPort;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.QuestionIntent;
import dev.platform.reading.tuvi.domain.qa.QuestionScope;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.Meter;

/**
 * Counters {@code qa.answer_source{source}}, {@code qa.intent{intent}}, {@code qa.scope{scope}} and
 * {@code qa.no_material{topic}} (Prometheus {@code qa_answer_source_total}, {@code
 * qa_intent_total}, {@code qa_scope_total}, {@code qa_no_material_total}). Every label value is
 * recorded at 0 first, so a source or intent that never occurs still shows as a zero series. Labels
 * are fixed ids.
 */
public final class OtelQaMetrics implements QaMetricsPort {

  static final AttributeKey<String> SOURCE = AttributeKey.stringKey("source");
  static final AttributeKey<String> INTENT = AttributeKey.stringKey("intent");
  static final AttributeKey<String> SCOPE = AttributeKey.stringKey("scope");
  static final AttributeKey<String> TOPIC = AttributeKey.stringKey("topic");

  private final LongCounter answers;
  private final LongCounter intents;
  private final LongCounter scopes;
  private final LongCounter noMaterial;

  public OtelQaMetrics(Meter meter) {
    this.answers =
        meter
            .counterBuilder("qa.answer_source")
            .setDescription("Stored first Q&A answers, by source (llm, extractive or facts)")
            .build();
    this.intents =
        meter
            .counterBuilder("qa.intent")
            .setDescription("Accepted Q&A questions, by primary matched intent (or none)")
            .build();
    for (AnswerSource s : AnswerSource.values()) {
      answers.add(0, Attributes.of(SOURCE, s.wire()));
    }
    for (String id : QuestionIntent.ids()) {
      intents.add(0, Attributes.of(INTENT, id));
    }
    intents.add(0, Attributes.of(INTENT, QuestionIntent.NONE));
    this.scopes =
        meter
            .counterBuilder("qa.scope")
            .setDescription(
                "Q&A questions past the guard, by scope decision; guard refusals count as out_of_scope")
            .build();
    for (QuestionScope.Scope s : QuestionScope.Scope.values()) {
      scopes.add(0, Attributes.of(SCOPE, s.wire()));
    }
    this.noMaterial =
        meter
            .counterBuilder("qa.no_material")
            .setDescription("Q&A questions whose knowledge-base lookup found no snippet, by topic")
            .build();
    for (QaTopic t : QaTopic.values()) {
      noMaterial.add(0, Attributes.of(TOPIC, t.name()));
    }
  }

  @Override
  public void scope(String scope) {
    scopes.add(1, Attributes.of(SCOPE, scope));
  }

  @Override
  public void noMaterial(String topic) {
    noMaterial.add(1, Attributes.of(TOPIC, topic));
  }

  @Override
  public void answered(AnswerSource source) {
    answers.add(1, Attributes.of(SOURCE, source.wire()));
  }

  /** An id outside the table counts as {@code none}, so the label set stays bounded. */
  @Override
  public void intent(String intentId) {
    String id = QuestionIntent.ids().contains(intentId) ? intentId : QuestionIntent.NONE;
    intents.add(1, Attributes.of(INTENT, id));
  }
}
