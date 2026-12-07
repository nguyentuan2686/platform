package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaMetricsPort;
import dev.platform.reading.core.application.site.QaSitePlugin;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.GuardResult;
import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.core.domain.qa.QuestionGuard;
import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.core.domain.qa.Sentinel;
import dev.platform.reading.core.domain.qa.Turn;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.ChartResult;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.qa.AnswerFilter;
import dev.platform.reading.tuvi.domain.qa.AnsweredTopic;
import dev.platform.reading.tuvi.domain.qa.ExtractiveAnswer;
import dev.platform.reading.tuvi.domain.qa.PromptBuilder;
import dev.platform.reading.tuvi.domain.qa.PromptKind;
import dev.platform.reading.tuvi.domain.qa.QaContext;
import dev.platform.reading.tuvi.domain.qa.QaContextBuilder;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.QuestionIntent;
import dev.platform.reading.tuvi.domain.qa.QuestionScope;
import dev.platform.reading.tuvi.domain.qa.TimingIntent;
import dev.platform.reading.tuvi.domain.qa.YearFact;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Tử vi chart facts, scope, prompts, and knowledge-base wording. */
public final class TuviQaPlugin implements QaSitePlugin<TuviQaPlugin.ChartContext> {
  private static final Logger LOG = LoggerFactory.getLogger(TuviQaPlugin.class);
  static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
  static final String LANG = "vi";
  private static final int MAX_SNIPPETS = 12;
  private static final int MAX_SNIPPET_CHARS = 3500;

  private final IdentityPort identity;
  private final ChartPort charts;
  private final KnowledgePort knowledge;
  private final QaFrames frames;
  private final Clock clock;
  private final QaMetricsPort metrics;

  public TuviQaPlugin(
      IdentityPort identity,
      ChartPort charts,
      KnowledgePort knowledge,
      QaFrames frames,
      Clock clock,
      QaMetricsPort metrics) {
    this.identity = identity;
    this.charts = charts;
    this.knowledge = knowledge;
    this.frames = frames;
    this.clock = clock;
    this.metrics = metrics;
  }

  public record ChartContext(ChartResult chart, Timing timing) {
    @Override
    public String toString() {
      return "ChartContext[redacted]";
    }
  }

  @Override
  public boolean supportsLanguage(String lang) {
    return LANG.equals(lang);
  }

  @Override
  public boolean supportsTopic(String topicKey) {
    return java.util.Arrays.stream(QaTopic.values())
        .anyMatch(topic -> topic.name().equals(topicKey));
  }

  @Override
  public ZoneId quotaZone() {
    return VN;
  }

  @Override
  public GuardResult guard(String question, String lang) {
    return QuestionGuard.check(question);
  }

  @Override
  public String cleanQuestion(String question) {
    return QuestionNormalizer.clean(question);
  }

  @Override
  public String normalizeForCache(String sanitized) {
    return QuestionNormalizer.normalize(sanitized);
  }

  @Override
  public Scope scope(String sanitized, String lang) {
    QuestionScope.Decision decision = QuestionScope.decision(sanitized);
    RefusalReason refusal =
        switch (decision.scope()) {
          case OUT_OF_SCOPE -> RefusalReason.OFF_TOPIC;
          case DAILY_TRIVIA -> RefusalReason.DAILY_TRIVIA;
          case IN_SCOPE, AMBIGUOUS -> null;
        };
    return new Scope(
        decision.scope().wire(),
        refusal,
        decision.scope() == QuestionScope.Scope.AMBIGUOUS || !decision.anchored());
  }

  @Override
  public String intent(String sanitized, String lang) {
    return QuestionIntent.detect(sanitized).primary();
  }

  /** The chip, or the one other area the question clearly names ({@link AnsweredTopic}). */
  @Override
  public String answeredTopic(String topicKey, String sanitized, String lang) {
    return AnsweredTopic.of(QaTopic.valueOf(topicKey), sanitized).name();
  }

  /** A free chat is a thread too: each follow-up uses one free chat of the day. */
  @Override
  public boolean freeFollowUps() {
    return true;
  }

  @Override
  public Context<ChartContext> prepare(
      String bearer, String topicKey, String sanitized, String lang) {
    Birth birth = identity.profile(bearer).orElseThrow(() -> new QaConflictException("no_profile"));
    ChartResult chart = charts.chart(birth);
    Timing timing = timing(QaTopic.valueOf(topicKey), birth, sanitized);
    return new Context<>(chart.chartHash(), timing.currentYear(), new ChartContext(chart, timing));
  }

  @Override
  public PromptData prompt(
      Context<ChartContext> context,
      String topicKey,
      String sanitized,
      List<Turn> history,
      QaKind kind,
      boolean followUp,
      String lang) {
    PromptKind promptKind =
        followUp ? PromptKind.FOLLOW_UP : kind == QaKind.PAID ? PromptKind.PAID : PromptKind.FREE;
    return build(
        context.facts().chart(),
        context.facts().timing(),
        QaTopic.valueOf(topicKey),
        sanitized,
        history,
        promptKind);
  }

  @Override
  public FilterResult filter(String answer, Prompt prompt, AnswerLimits limits, String lang) {
    return AnswerFilter.check(
        answer, limits, PromptBuilder.askedYears(prompt), PromptBuilder.askedVerdicts(prompt));
  }

  @Override
  public Optional<Decline> sentinel(String answer, String lang) {
    return Sentinel.detect(answer)
        .map(
            reason ->
                new Decline(
                    reason,
                    reason == RefusalReason.OFF_TOPIC ? "ngoai_pham_vi" : "khong_du_tu_lieu"));
  }

  @Override
  public long knowledgeVersion() {
    return knowledge.version();
  }

  @Override
  public int promptVersion() {
    return PromptBuilder.PROMPT_VERSION;
  }

  @Override
  public String refusal(RefusalReason reason, String topicKey, String lang) {
    return frames.forRefusal(reason, QaTopic.valueOf(topicKey));
  }

  @Override
  public String frame(Frame frame, String lang) {
    return switch (frame) {
      case BUSY -> frames.busy();
      case QUEUED -> frames.queued();
      case REFUNDED -> frames.refunded();
      case DISCLAIMER -> frames.disclaimer();
      case FACTS -> frames.noMaterial();
      case EXTRACTIVE -> frames.extractive();
    };
  }

  /** Context, snippets (first hit per chain, at most 12 and 3,500 chars) and the prompt. */
  private PromptData build(
      ChartResult chart,
      Timing timing,
      QaTopic topic,
      String sanitized,
      List<Turn> history,
      PromptKind kind) {
    QaContext ctx =
        QaContextBuilder.build(
            chart.chart(),
            timing.layers(),
            topic,
            QuestionNormalizer.normalize(sanitized),
            timing.intent(),
            timing.currentYear());
    ctx = worded(ctx, topic);
    List<String> snippets = new ArrayList<>();
    List<String> keys = new ArrayList<>();
    int chars = 0;
    // each year's Tứ Hóa on the topic's palaces first, labelled with the year it belongs to
    years:
    for (YearFact y : ctx.years()) {
      for (YearSource src : yearSources(y)) {
        if (keys.contains(src.key().value())) {
          continue;
        }
        Optional<String> text = knowledge.find(src.key(), LANG);
        if (text.isEmpty()) {
          continue;
        }
        String snippet =
            y.label() + ", " + src.fact() + ": " + text.get().replace("{", "").replace("}", "");
        if (snippets.size() >= MAX_SNIPPETS || chars + snippet.length() > MAX_SNIPPET_CHARS) {
          break years;
        }
        chars += snippet.length();
        snippets.add(snippet);
        keys.add(src.key().value());
      }
    }
    chains:
    for (List<KnowledgeKey> chain : ctx.lookupChains()) {
      if (snippets.size() >= MAX_SNIPPETS) {
        break;
      }
      for (KnowledgeKey key : chain) {
        Optional<String> text = knowledge.find(key, LANG);
        if (text.isEmpty()) {
          continue;
        }
        if (!keys.contains(key.value())) {
          String snippet = text.get().replace("{", "").replace("}", "");
          if (chars + snippet.length() > MAX_SNIPPET_CHARS) {
            break chains;
          }
          chars += snippet.length();
          snippets.add(snippet);
          keys.add(key.value());
        }
        break;
      }
    }
    Prompt prompt = PromptBuilder.build(topic, LANG, snippets, ctx, sanitized, history, kind);
    Fallback fallback = kind == PromptKind.FOLLOW_UP ? null : extractive(topic, ctx, kind);
    return new PromptData(prompt, keys, fallback);
  }

  /**
   * The knowledge-base answer for a first question: per palace the first hit of each of its lookup
   * chains (as for the prompt), composed and filtered like a model answer. Null when it cannot pass
   * the filter; the reason is logged as a rule name only.
   */
  private Fallback extractive(QaTopic topic, QaContext ctx, PromptKind kind) {
    List<List<String>> byPalace = new ArrayList<>();
    List<String> seen = new ArrayList<>();
    List<String> missed = new ArrayList<>();
    int found = 0;
    for (List<List<KnowledgeKey>> chains : ctx.palaceChains()) {
      List<String> own = new ArrayList<>();
      for (List<KnowledgeKey> chain : chains) {
        boolean hit = false;
        for (KnowledgeKey key : chain) {
          Optional<String> text = knowledge.find(key, LANG);
          if (text.isEmpty()) {
            continue;
          }
          hit = true;
          if (!seen.contains(key.value())) {
            seen.add(key.value());
            own.add(text.get().replace("{", "").replace("}", ""));
          }
          break;
        }
        if (!hit) {
          chain.forEach(k -> missed.add(k.value()));
        }
      }
      found += own.size();
      byPalace.add(own);
    }
    if (found == 0) {
      // the gap to write: knowledge key ids only, never the question or birth data
      metrics.noMaterial(topic.name());
      LOG.warn("qa no material topic={} missed_keys={}", topic, missed);
    }
    // per year, the snippet of each hit (a text already used for an earlier year is not repeated)
    List<List<String>> byYear = new ArrayList<>();
    for (YearFact y : ctx.years()) {
      List<String> own = new ArrayList<>();
      for (YearSource src : yearSources(y)) {
        if (seen.contains(src.key().value())) {
          continue;
        }
        Optional<String> text = knowledge.find(src.key(), LANG);
        if (text.isPresent()) {
          seen.add(src.key().value());
          own.add(text.get().replace("{", "").replace("}", ""));
        }
      }
      found += own.size();
      byYear.add(own);
    }
    AnswerLimits limits = kind == PromptKind.PAID ? AnswerLimits.PAID : AnswerLimits.FREE;
    Optional<String> composed = ExtractiveAnswer.compose(topic, ctx, byPalace, byYear, limits);
    if (composed.isEmpty()) {
      return null;
    }
    FilterResult filtered =
        AnswerFilter.check(composed.get(), limits, ctx.askedYears(), verdictWords(ctx));
    if (filtered instanceof FilterResult.Reject reject) {
      LOG.info("qa extractive answer rejected topic={} rule={}", topic, reject.rule());
      return null;
    }
    return new Fallback(
        ((FilterResult.Pass) filtered).cleaned(),
        found > 0 ? AnswerSource.EXTRACTIVE : AnswerSource.FACTS);
  }

  /** A knowledge text that explains a year: its key and the chart fact it is about. */
  private record YearSource(KnowledgeKey key, String fact) {}

  /**
   * The texts behind a year, in order: each yearly Tứ Hóa on the topic's palaces ({@code
   * tuvi:palace=P:tuhoa=M}), then each star of the verdict's reasons ({@code tuvi:star=S}).
   */
  private static List<YearSource> yearSources(YearFact y) {
    List<YearSource> out = new ArrayList<>();
    for (YearFact.Hit hit : y.hits()) {
      if (hit.key() != null) {
        out.add(new YearSource(hit.key(), hit.text()));
      }
    }
    if (y.verdict() != null) {
      for (YearlyVerdict.Reason r : y.verdict().reasons()) {
        if (!r.star().isEmpty()) {
          out.add(new YearSource(KnowledgeKey.star(r.star()), r.factVi()));
        }
      }
    }
    return out;
  }

  /** The level word of each asked year's verdict, for the filter. */
  private static Map<Integer, String> verdictWords(QaContext ctx) {
    Map<Integer, String> out = new LinkedHashMap<>();
    for (YearFact y : ctx.years()) {
      if (y.verdict() != null) {
        out.put(y.year(), y.verdict().level().wordVi());
      }
    }
    return out;
  }

  /**
   * Each verdict in the knowledge base's words: the outcome frame {@code
   * verdict_<topic>_<level>_<situation>}, else {@code verdict_<topic>_<level>}, each reason its
   * fact plus the frame {@code verdict_reason_<code>}. Without a served frame the computed wording
   * stays (topic and level word, the bare fact).
   */
  private QaContext worded(QaContext ctx, QaTopic topic) {
    if (ctx.years().stream().allMatch(y -> y.verdict() == null)) {
      return ctx;
    }
    List<YearFact> years = new ArrayList<>();
    for (YearFact y : ctx.years()) {
      if (y.verdict() == null) {
        years.add(y);
        continue;
      }
      YearlyVerdict.Verdict v = y.verdict();
      String generic = "verdict_" + topic.name().toLowerCase(Locale.ROOT) + "_" + v.level().wire();
      Optional<String> situated =
          v.situation().isEmpty() ? Optional.empty() : frameText(generic + "_" + v.situation());
      String outcome =
          situated.or(() -> frameText(generic)).map(TuviQaPlugin::clause).orElse(y.outcomeVi());
      List<String> reasons = new ArrayList<>();
      for (YearlyVerdict.Reason r : v.reasons()) {
        reasons.add(
            frameText("verdict_reason_" + r.code())
                .map(t -> r.factVi() + " – " + clause(t))
                .orElse(r.factVi()));
      }
      years.add(y.withWording(outcome, reasons));
    }
    return new QaContext(
        ctx.lookupChains(),
        ctx.facts(),
        years,
        ctx.currentYear(),
        ctx.timing(),
        ctx.palaceChains(),
        ctx.askedYears());
  }

  /** A frame's text, if one is served (drafts only with the preview switch). */
  private Optional<String> frameText(String id) {
    return knowledge.find(new KnowledgeKey("tuvi:frame=" + id), LANG).map(String::strip);
  }

  /** A frame sentence as a clause: no final full stop, first letter lower case. */
  private static String clause(String sentence) {
    String s = sentence.endsWith(".") ? sentence.substring(0, sentence.length() - 1) : sentence;
    return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
  }

  /**
   * Timing intent of a question and the yearly flow layer of each year it needs, by calendar year
   * in order (one daily call per year, at most {@value TimingIntent#MAX_TARGET_YEARS}).
   */
  private record Timing(TimingIntent intent, int currentYear, Map<Integer, FlowLayer> layers) {}

  /**
   * Each named year (any topic) reads that year's flow layer (1 July always lies in its lunar year;
   * this year reads today's); VanNam without one reads today's; anything else needs no daily call.
   */
  private Timing timing(QaTopic topic, Birth birth, String sanitized) {
    LocalDate today = clock.instant().atZone(VN).toLocalDate();
    TimingIntent intent = TimingIntent.detect(sanitized, today.getYear());
    List<Integer> years =
        intent.asksYears()
            ? intent.targetYears()
            : topic == QaTopic.VanNam ? List.of(today.getYear()) : List.of();
    Map<Integer, FlowLayer> layers = new LinkedHashMap<>();
    for (int y : years) {
      LocalDate date = y == today.getYear() ? today : LocalDate.of(y, 7, 1);
      layers.put(y, charts.daily(birth, date).facts().yearly());
    }
    return new Timing(intent, today.getYear(), layers);
  }
}
