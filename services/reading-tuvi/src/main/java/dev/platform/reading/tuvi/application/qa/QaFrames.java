package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The server-side Q&A frames ({@code tuvi:frame=qa_*}); the LLM never writes these texts. */
public class QaFrames {

  private static final Logger LOG = LoggerFactory.getLogger(QaFrames.class);
  static final String LANG = "vi";

  /** Used only if the disclaimer frame is missing, so an answer never goes out without one. */
  static final String FALLBACK_DISCLAIMER =
      "Lời ta nói là nội dung do AI biên soạn, mang tính tham khảo và giải trí thôi con nhé.";

  private final KnowledgePort knowledge;

  public QaFrames(KnowledgePort knowledge) {
    this.knowledge = knowledge;
  }

  public String disclaimer() {
    String text = frame("qa_disclaimer");
    return text.isEmpty() ? FALLBACK_DISCLAIMER : text;
  }

  /**
   * The refusal text; an out-of-scope question also gets example questions for its {@code topic}.
   */
  public String forRefusal(RefusalReason reason, QaTopic topic) {
    if (reason == RefusalReason.OFF_TOPIC || reason == RefusalReason.CHITCHAT) {
      return frame(reason == RefusalReason.CHITCHAT ? "qa_chitchat" : "qa_out_of_scope")
          + " "
          + frame("qa_examples_" + topic.name().toLowerCase(java.util.Locale.ROOT));
    }
    return frame(
        switch (reason) {
          case MEDICAL -> "qa_refuse_medical";
          case LEGAL -> "qa_refuse_legal";
          case FINANCE -> "qa_refuse_finance";
          case GAMBLING -> "qa_refuse_gambling";
          case DEATH -> "qa_refuse_death";
          case SELF_HARM -> "qa_refuse_selfharm";
          case RITUAL -> "qa_refuse_ritual";
          case INSUFFICIENT -> "qa_insufficient";
          case INJECTION, OFF_TOPIC -> "qa_refuse_offtopic";
          case DAILY_TRIVIA -> "qa_daily_trivia";
          case CHITCHAT -> "qa_chitchat";
          case OTHER_PERSON -> "qa_refuse_other_person";
        });
  }

  public String queued() {
    return frame("qa_queued");
  }

  public String busy() {
    return frame("qa_busy");
  }

  /** A question that could not be answered this time (not counted): ask again. */
  public String retry() {
    return frame("qa_retry");
  }

  /** A follow-up already answered by the thread (every attempt only repeated it; not counted). */
  public String repeat() {
    return frame("qa_repeat");
  }

  public String refunded() {
    return frame("qa_refunded");
  }

  /**
   * The one line that closes a knowledge-base answer to a question touching investment, loans or
   * lending: the reading is a tài lộc tendency, not financial advice. Empty when the frame is
   * missing.
   */
  public String financeCaution() {
    return frame("qa_finance_caution");
  }

  /** The note under a chart-facts-only answer: the material for this point is still missing. */
  public String noMaterial() {
    return frame("qa_no_material");
  }

  /** The note under an answer compiled from the knowledge base (no model could answer). */
  public String extractive() {
    return frame("qa_extractive");
  }

  private String frame(String id) {
    return knowledge
        .find(KnowledgeKey.frame(id), LANG)
        .orElseGet(
            () -> {
              LOG.warn("qa frame {} missing from the knowledge base", id);
              return "";
            });
  }
}
