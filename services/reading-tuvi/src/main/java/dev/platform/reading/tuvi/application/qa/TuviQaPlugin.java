package dev.platform.reading.tuvi.application.qa;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaMetricsPort;
import dev.platform.reading.core.application.qa.QaNotFoundException;
import dev.platform.reading.core.application.qa.QaOutcome.NeedsChoice;
import dev.platform.reading.core.application.qa.SubjectChoice;
import dev.platform.reading.core.application.qa.SubjectChoiceException;
import dev.platform.reading.core.application.qa.SubjectRefusedException;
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
import dev.platform.reading.tuvi.application.UpstreamUnavailableException;
import dev.platform.reading.tuvi.application.UpstreamValidationException;
import dev.platform.reading.tuvi.application.folk.FolkTexts;
import dev.platform.reading.tuvi.application.qa.IdentityPort.Relative;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.folk.FolkAgeOmens;
import dev.platform.reading.tuvi.domain.number.Gender;
import dev.platform.reading.tuvi.domain.number.NapAm;
import dev.platform.reading.tuvi.domain.qa.AnswerFilter;
import dev.platform.reading.tuvi.domain.qa.AnsweredTopic;
import dev.platform.reading.tuvi.domain.qa.AskedPerson;
import dev.platform.reading.tuvi.domain.qa.ExtractiveAnswer;
import dev.platform.reading.tuvi.domain.qa.FolkGrounding;
import dev.platform.reading.tuvi.domain.qa.FolkIntent;
import dev.platform.reading.tuvi.domain.qa.FolkLines;
import dev.platform.reading.tuvi.domain.qa.LifeStageGrounding;
import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict;
import dev.platform.reading.tuvi.domain.qa.OtherPersonChart;
import dev.platform.reading.tuvi.domain.qa.PassageRelevance;
import dev.platform.reading.tuvi.domain.qa.PromptBuilder;
import dev.platform.reading.tuvi.domain.qa.PromptKind;
import dev.platform.reading.tuvi.domain.qa.QaContext;
import dev.platform.reading.tuvi.domain.qa.QaContextBuilder;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.QuestionIntent;
import dev.platform.reading.tuvi.domain.qa.QuestionScope;
import dev.platform.reading.tuvi.domain.qa.RelativeMention;
import dev.platform.reading.tuvi.domain.qa.StarGrounding;
import dev.platform.reading.tuvi.domain.qa.ThaiTueLines;
import dev.platform.reading.tuvi.domain.qa.ThreadRepeat;
import dev.platform.reading.tuvi.domain.qa.ThreadSubject;
import dev.platform.reading.tuvi.domain.qa.TimingIntent;
import dev.platform.reading.tuvi.domain.qa.Trajectory;
import dev.platform.reading.tuvi.domain.qa.TrajectoryTemplate;
import dev.platform.reading.tuvi.domain.qa.YearFact;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
  private final FolkTexts folk;

  /** At most this many folk passages ({@code tuvi:folk=*}) per prompt. */
  private static final int MAX_FOLK_SNIPPETS = 3;

  public TuviQaPlugin(
      IdentityPort identity,
      ChartPort charts,
      KnowledgePort knowledge,
      QaFrames frames,
      Clock clock,
      QaMetricsPort metrics,
      FolkTexts folk) {
    this.identity = identity;
    this.charts = charts;
    this.knowledge = knowledge;
    this.frames = frames;
    this.clock = clock;
    this.metrics = metrics;
    this.folk = folk;
  }

  /**
   * {@code person}: the relative the chart belongs to (the prompt names them), null for the
   * caller's own chart.
   */
  public record ChartContext(ChartResult chart, Timing timing, Birth birth, AskedPerson person) {

    ChartContext(ChartResult chart, Timing timing, Birth birth) {
      this(chart, timing, birth, null);
    }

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
    // another person's chart or birth data is never read from the asker's chart (manual test
    // 2026-12-13); decided before the chart, never charged. A family member the question names as
    // the asker's own ("lá số của mẹ tôi") is decided in prepare, once the saved relatives and
    // the choice are known (relatives: read their saved chart, else refused as here)
    if (OtherPersonChart.asks(sanitized) && !namesRelative(sanitized)) {
      return new Scope("other_person", RefusalReason.OTHER_PERSON, false);
    }
    QuestionScope.Decision decision = QuestionScope.decision(sanitized);
    RefusalReason refusal =
        switch (decision.scope()) {
          case OUT_OF_SCOPE -> RefusalReason.OFF_TOPIC;
          case DAILY_TRIVIA -> RefusalReason.DAILY_TRIVIA;
          case CHITCHAT -> RefusalReason.CHITCHAT;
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

  /**
   * The caller's chart hash for the free-quota view (profile, then chart-svc). A chart-svc outage
   * leaves it out (logged): the view then shows the per-subject count, and a new free chat is still
   * held to the per-chart limit when it is asked.
   */
  @Override
  public Optional<String> chartHash(String bearer) {
    Optional<Birth> birth = identity.profile(bearer);
    if (birth.isEmpty()) {
      return Optional.empty();
    }
    try {
      return Optional.of(charts.chart(birth.get()).chartHash());
    } catch (UpstreamUnavailableException | UpstreamValidationException e) {
      LOG.warn("qa free quota without chart error={}", e.getClass().getSimpleName());
      return Optional.empty();
    }
  }

  @Override
  public Context<ChartContext> prepare(
      String bearer, String topicKey, String sanitized, String lang) {
    Birth birth = identity.profile(bearer).orElseThrow(() -> new QaConflictException("no_profile"));
    ChartResult chart = charts.chart(birth);
    Timing timing =
        timing(
            QaTopic.valueOf(topicKey),
            birth,
            TimingIntent.detect(sanitized, clock.instant().atZone(VN).toLocalDate()),
            false,
            FolkIntent.detect(sanitized).direct());
    return new Context<>(
        chart.chartHash(), timing.currentYear(), new ChartContext(chart, timing, birth));
  }

  /**
   * Chooses the chart (spec "Chọn lá số"), in order: a relative by id (its own pass check, none on
   * a follow-up: it was paid with the first question); with {@code auto} and not {@code asSelf}, a
   * relative or family group the question names (one saved and a family pass: theirs; no pass:
   * {@code need_family_pass}; several: {@code choose_relative}; none: {@code need_relative}, or
   * refused {@code other_person} when the question gives that person's birth data); otherwise the
   * caller's own chart, where a family member's chart or birth data is still refused. Nothing is
   * charged here.
   */
  @Override
  public Context<ChartContext> prepare(
      String bearer, String topicKey, String sanitized, String lang, SubjectChoice choice) {
    if (choice.relativeId() != null) {
      Relative r =
          identity.relative(bearer, choice.relativeId()).orElseThrow(QaNotFoundException::new);
      refuseAnotherPerson(r, sanitized);
      if (!choice.followUp() && !identity.hasFamily(bearer)) {
        throw new SubjectChoiceException(
            NeedsChoice.NEED_FAMILY_PASS, r.relation(), List.of(option(r)));
      }
      return forRelative(r, topicKey, sanitized);
    }
    if (choice.auto() && !choice.asSelf()) {
      Optional<String> relation = RelativeMention.find(sanitized);
      Optional<Set<String>> group =
          relation.isPresent() ? Optional.empty() : RelativeMention.group(sanitized);
      if (relation.isPresent() || group.isPresent()) {
        Set<String> wanted = relation.map(Set::of).orElseGet(group::orElseThrow);
        List<Relative> saved =
            identity.relatives(bearer).stream().filter(r -> wanted.contains(r.relation())).toList();
        String named = relation.orElse(null);
        if (saved.isEmpty()) {
          if (OtherPersonChart.asks(sanitized)) {
            throw new SubjectRefusedException(RefusalReason.OTHER_PERSON);
          }
          throw new SubjectChoiceException(NeedsChoice.NEED_RELATIVE, named, List.of());
        }
        if (saved.size() > 1 || group.isPresent()) {
          throw new SubjectChoiceException(
              NeedsChoice.CHOOSE_RELATIVE,
              named,
              saved.stream().map(TuviQaPlugin::option).toList());
        }
        Relative r = saved.getFirst();
        refuseAnotherPerson(r, sanitized);
        if (!identity.hasFamily(bearer)) {
          throw new SubjectChoiceException(
              NeedsChoice.NEED_FAMILY_PASS, r.relation(), List.of(option(r)));
        }
        return forRelative(r, topicKey, sanitized);
      }
    }
    if (namesRelative(sanitized) && OtherPersonChart.asks(sanitized)) {
      // the caller's own chart, but the question asks for a family member's chart or gives their
      // birth data: refused as the scope would (manual test 2026-12-13)
      throw new SubjectRefusedException(RefusalReason.OTHER_PERSON);
    }
    return prepare(bearer, topicKey, sanitized, lang);
  }

  /** A refusal for a picked relative is stored under them; another account's id is not found. */
  @Override
  public Subject subject(String bearer, UUID relativeId) {
    Relative r = identity.relative(bearer, relativeId).orElseThrow(QaNotFoundException::new);
    return new Subject(r.id(), r.relation(), r.label());
  }

  /**
   * On {@code r}'s chart, a question that asks for another person's chart or gives their birth data
   * ("mẹ tôi sinh năm 1960" with the son picked, "bạn gái nó sinh năm 1996") is refused, never read
   * on {@code r}'s chart (review I1, FB4 class); {@code r}'s own ("lá số của con trai tôi", "con
   * trai tôi sinh năm 2015") is not.
   */
  private static void refuseAnotherPerson(Relative r, String sanitized) {
    if (OtherPersonChart.asks(RelativeMention.withoutRelation(sanitized, r.relation()))) {
      throw new SubjectRefusedException(RefusalReason.OTHER_PERSON);
    }
  }

  /** A relative or family group named as the asker's own ("mẹ tôi", "bố mẹ tôi"). */
  private static boolean namesRelative(String sanitized) {
    return RelativeMention.find(sanitized).isPresent()
        || RelativeMention.group(sanitized).isPresent();
  }

  private static NeedsChoice.Option option(Relative r) {
    return new NeedsChoice.Option(r.id(), r.label());
  }

  /** {@code r}'s chart, flow and the person line of the prompt (relation, label, gender, age). */
  private Context<ChartContext> forRelative(Relative r, String topicKey, String sanitized) {
    ChartResult chart = charts.chart(r.birth());
    Timing timing =
        timing(
            QaTopic.valueOf(topicKey),
            r.birth(),
            TimingIntent.detect(sanitized, clock.instant().atZone(VN).toLocalDate()),
            false,
            FolkIntent.detect(sanitized).direct());
    int lunarAge = timing.currentYear() - chart.chart().lunarBirthYear() + 1;
    AskedPerson person = new AskedPerson(r.relation(), r.label(), r.birth().gender(), lunarAge);
    return new Context<>(
        chart.chartHash(),
        timing.currentYear(),
        new ChartContext(chart, timing, r.birth(), person),
        new Subject(r.id(), r.relation(), r.label()));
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
    QaTopic topic = QaTopic.valueOf(topicKey);
    TimingIntent own = context.facts().timing().intent();
    return build(
        context.facts().chart(),
        followUp
            ? followUpTiming(context.facts(), topic, sanitized, history)
            : context.facts().timing(),
        topic,
        followUp ? withBareYears(context.facts(), sanitized, history) : sanitized,
        history,
        promptKind,
        followUp
            ? ThreadSubject.of(sanitized, history.stream().map(Turn::question).toList())
            : ThreadSubject.own(sanitized),
        // "về sau", "lâu dài" that names no year: a follow-up (prod 2026-12-13) or a first question
        // (manual test 2026-12-13) reads the whole-life line and the đại hạn
        own.longRange() && !own.asksYears(),
        context.facts().person(),
        context.facts().birth());
  }

  @Override
  public FilterResult filter(String answer, Prompt prompt, AnswerLimits limits, String lang) {
    FilterResult result =
        AnswerFilter.check(
            answer, limits, PromptBuilder.askedYears(prompt), PromptBuilder.askedVerdicts(prompt));
    if (result instanceof FilterResult.Pass pass) {
      String promptText =
          String.join("\n", prompt.messages().stream().map(Prompt.Msg::content).toList());
      // every "<star> Hóa <x>" stated must be one the prompt gives (eval 2026-12-08)
      if (StarGrounding.ungrounded(pass.cleaned(), promptText).isPresent()) {
        return new FilterResult.Reject("grounding");
      }
      // Tam Tai, sao hạn, Kim Lâu... only as the prompt's folk lines give them, said as folk
      // (age omens Task 5)
      if (FolkGrounding.ungrounded(pass.cleaned(), promptText).isPresent()) {
        return new FilterResult.Reject("folk");
      }
      String user = prompt.messages().getLast().content();
      // "trung niên", "về già" only with a whole-life line or material that says them (prod
      // 2026-12-13)
      if (LifeStageGrounding.ungrounded(pass.cleaned(), user).isPresent()) {
        return new FilterResult.Reject("lifestage");
      }
      // a follow-up must add to the thread, never say an earlier answer again (local test
      // 2026-12-08: a repeat wastes a paid or limited question)
      List<String> earlier = ThreadRepeat.earlierAnswers(user);
      if (ThreadRepeat.repeated(pass.cleaned(), earlier).isPresent()) {
        return withoutRepeats(pass.cleaned(), earlier, prompt, limits);
      }
    }
    return result;
  }

  /**
   * A follow-up answer that is mostly new keeps its new sentences only; one that is mostly a repeat
   * (less than half left, or what is left fails a rule) is regenerated (eval 2026-12-08: gemini
   * restated one sentence of an otherwise new "kể thêm" answer on both attempts).
   */
  private static FilterResult withoutRepeats(
      String answer, List<String> earlier, Prompt prompt, AnswerLimits limits) {
    String kept = ThreadRepeat.withoutRepeats(answer, earlier);
    if (kept.length() * 2 < answer.length()) {
      return new FilterResult.Reject("repeat");
    }
    FilterResult again =
        AnswerFilter.check(
            kept, limits, PromptBuilder.askedYears(prompt), PromptBuilder.askedVerdicts(prompt));
    if (!(again instanceof FilterResult.Pass pass)) {
      return new FilterResult.Reject("repeat");
    }
    // dropping a repeated sentence may drop the "dân gian" a kept folk name leaned on
    String promptText =
        String.join("\n", prompt.messages().stream().map(Prompt.Msg::content).toList());
    return FolkGrounding.ungrounded(pass.cleaned(), promptText).isPresent()
        ? new FilterResult.Reject("folk")
        : again;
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
      case RETRY -> frames.retry();
      case REPEAT -> frames.repeat();
      case QUEUED -> frames.queued();
      case REFUNDED -> frames.refunded();
      case DISCLAIMER -> frames.disclaimer();
      case FACTS -> frames.noMaterial();
      case EXTRACTIVE -> frames.extractive();
      case NEED_RELATIVE -> frames.needRelative();
      case CHOOSE_RELATIVE -> frames.chooseRelative();
      case NEED_FAMILY_PASS -> frames.needFamilyPass();
    };
  }

  /**
   * Context, snippets (first hit per chain, at most 12 and 3,500 chars) and the prompt. Palaces and
   * passages come from {@code subject}'s selection: a follow-up that only points back is read on
   * the thread's subject. {@code longRange}: a follow-up about the long run also gets the
   * whole-life line and the đại hạn, even with an earlier question's years.
   */
  private PromptData build(
      ChartResult chart,
      Timing timing,
      QaTopic topic,
      String sanitized,
      List<Turn> history,
      PromptKind kind,
      ThreadSubject subject,
      boolean longRange,
      AskedPerson person,
      Birth birth) {
    QaContext ctx =
        QaContextBuilder.build(
            chart.chart(),
            timing.layers(),
            topic,
            QuestionNormalizer.normalize(subject.selection()),
            longRange ? timing.intent().withTiming() : timing.intent(),
            timing.currentYear());
    ctx = worded(ctx, topic, subject.founder());
    if (timing.inherited()) {
      // the earlier question's years and verdicts as background: this question asks none
      ctx =
          new QaContext(
              ctx.lookupChains(),
              ctx.facts(),
              ctx.years(),
              ctx.currentYear(),
              ctx.timing(),
              ctx.palaceChains(),
              List.of(),
              "");
    }
    if (ctx.askedYears().isEmpty() && (!timing.inherited() || longRange)) {
      ctx = ctx.withLifeLine(lifeLine(chart, topic));
    }
    // each year's Thái Tuế ring and (folk part on) folk omens, read on the subject's own chart:
    // a relative's from their birth year and gender, without Kim Lâu or Hoang Ốc
    List<YearOmens> omens = yearOmens(chart, timing, birth);
    FolkIntent folkIntent = FolkIntent.detect(sanitized);
    boolean kimLau = person == null && (folkIntent.wedding() || folkIntent.house());
    boolean hoangOc = person == null && folkIntent.house();
    List<String> yearLines = new ArrayList<>();
    for (YearOmens y : omens) {
      y.ring().ifPresent(yearLines::add);
      y.folk().ifPresent(o -> yearLines.add(FolkLines.line(o, y.year(), kimLau, hoangOc)));
    }
    ctx = ctx.withYearLines(yearLines);
    boolean caution = QuestionGuard.financeCaution(subject.selection());
    boolean keepMenh = SELF.equals(QuestionIntent.detect(sanitized).primary());
    List<String> snippets = new ArrayList<>();
    List<String> keys = new ArrayList<>();
    int chars = 0;
    if (keepMenh) {
      // a question about the asker's own nature ("mệnh của tôi là gì") also reads the nạp âm
      // (eval 2026-12-08: the prompt had no bản mệnh at all)
      KnowledgeKey napam = KnowledgeKey.napam(NapAm.key(chart.chart().lunarBirthYear()));
      Optional<String> text = knowledge.find(napam, LANG);
      if (text.isPresent()) {
        String snippet = text.get().replace("{", "").replace("}", "");
        snippets.add(snippet);
        keys.add(napam.value());
        chars += snippet.length();
      }
    }
    // each year's Tứ Hóa on the topic's palaces first, labelled with the year it belongs to
    // a "kể thêm" turn does not say the year passages of the thread again
    years:
    for (YearFact y : subject.more() > 0 ? List.<YearFact>of() : ctx.years()) {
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
    // then at most three folk passages of those years; the ring's passages come right after the
    // year sources only when the year is the question (Vận năm, a folk omen), else after the
    // topic's own passages: first in a Tình duyên answer they led the model off the topic
    boolean yearFocus = topic == QaTopic.VanNam || folkIntent.direct();
    List<Passage> ring = subject.more() > 0 ? List.<Passage>of() : ringPassages(chart, ctx, omens);
    List<Passage> folkList =
        subject.more() > 0 ? List.<Passage>of() : folkPassages(ctx, omens, kimLau, hoangOc);
    List<Passage> early = new ArrayList<>();
    if (yearFocus) {
      early.addAll(ring);
      early.addAll(folkList);
    }
    chars = addPassages(early, snippets, keys, chars);
    // only the topic's palaces ground the answer (PassageRelevance); a "kể thêm" turn skips the
    // passages the thread already had: the n-th one reads the n-th next hit of each chain
    boolean personal = keepMenh || ctx.facts().size() == 1;
    chains:
    for (List<KnowledgeKey> chain : ctx.lookupChains()) {
      if (snippets.size() >= MAX_SNIPPETS) {
        break;
      }
      int skip = subject.more();
      for (KnowledgeKey key : PassageRelevance.relevant(chain, personal)) {
        Optional<String> text = knowledge.find(key, LANG);
        if (text.isEmpty()) {
          continue;
        }
        if (skip-- > 0) {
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
    if (!yearFocus) {
      chars = addPassages(ring, snippets, keys, chars);
      addPassages(folkList, snippets, keys, chars);
    }
    Prompt prompt =
        PromptBuilder.build(
            topic, LANG, snippets, ctx, sanitized, history, kind, caution, subject, person);
    // a relative's question has no knowledge-base answer: it speaks of the chart as the caller's
    Fallback fallback =
        kind == PromptKind.FOLLOW_UP || person != null
            ? null
            : extractive(topic, ctx, kind, keepMenh, caution ? frames.financeCaution() : "");
    return new PromptData(prompt, keys, fallback);
  }

  /**
   * A year's {@code THÁI TUẾ NĂM} line (empty from an older chart-svc) and its folk omens (empty
   * while the folk part is off).
   */
  private record YearOmens(
      int year, FlowLayer layer, Optional<String> ring, Optional<FolkAgeOmens> folk) {}

  /** A resolved passage: its knowledge key and the labelled snippet. */
  private record Passage(String key, String text) {}

  /** Each calendar year of {@code timing}, in order (year 0, "this year" unknown, has none). */
  private List<YearOmens> yearOmens(ChartResult chart, Timing timing, Birth birth) {
    List<YearOmens> out = new ArrayList<>();
    if (timing.layers().isEmpty()) {
      return out;
    }
    boolean folkOn = folk.enabled();
    timing
        .layers()
        .forEach(
            (year, layer) -> {
              if (year > 0) {
                out.add(
                    new YearOmens(
                        year,
                        layer,
                        ThaiTueLines.line(chart.chart(), layer, year),
                        folkOn ? folkOmens(chart, birth, year, layer) : Optional.empty()));
              }
            });
    return out;
  }

  /**
   * The folk omens of the subject for the lunar year the layer stands for ({@link
   * FolkAgeOmens#viewLunarYear}: before Tết "this year" is still the previous one).
   */
  private static Optional<FolkAgeOmens> folkOmens(
      ChartResult chart, Birth birth, int year, FlowLayer layer) {
    int view;
    try {
      view = FolkAgeOmens.viewLunarYear(year, layer.branch());
    } catch (IllegalArgumentException e) {
      // a layer whose branch is neither the year's nor the one before breaks the chart-svc
      // contract: no folk line rather than one for a guessed year
      LOG.warn("qa folk line skipped year={} reason=layer_branch", year);
      return Optional.empty();
    }
    Gender gender = "female".equals(birth.gender()) ? Gender.FEMALE : Gender.MALE;
    return FolkAgeOmens.of(chart.chart().lunarBirthYear(), gender, view);
  }

  /**
   * The ring's passages, each labelled with its year: {@code tuvi:luu=ThaiTue} always, Tang Môn,
   * Bạch Hổ and Điếu Khách only on a palace the answer reads or the lưu niên palace.
   */
  private List<Passage> ringPassages(ChartResult chart, QaContext ctx, List<YearOmens> omens) {
    List<Passage> out = new ArrayList<>();
    Set<String> read = new HashSet<>();
    ctx.facts().forEach(f -> read.add(f.palaceNameVi()));
    for (YearOmens y : omens) {
      String label = QaContextBuilder.label(y.year(), ctx.currentYear());
      String flow = chart.chart().palace(y.layer().palaceKey()).nameVi();
      for (ThaiTueLines.Placed p : ThaiTueLines.placed(y.layer())) {
        String palace = chart.chart().palace(p.palaceKey()).nameVi();
        if (!p.star().equals("ThaiTue") && !read.contains(palace) && !palace.equals(flow)) {
          continue;
        }
        KnowledgeKey key = KnowledgeKey.luu(p.star());
        knowledge
            .find(key, LANG)
            .ifPresent(
                t ->
                    out.add(
                        new Passage(
                            key.value(),
                            label
                                + ", lưu "
                                + p.starVi()
                                + " ở cung "
                                + palace
                                + ": "
                                + t.replace("{", "").replace("}", ""))));
      }
    }
    return out;
  }

  /**
   * At most {@value #MAX_FOLK_SNIPPETS} folk passages in the order Kim Lâu ({@code kimLau}: a
   * wedding or house question), Hoang Ốc ({@code hoangOc}: a house question), Thái Tuế, Tam Tai,
   * sao, hạn (each kind over the years in order), each labelled with its year; none while the part
   * is off.
   */
  private List<Passage> folkPassages(
      QaContext ctx, List<YearOmens> omens, boolean kimLau, boolean hoangOc) {
    List<Passage> folkPassages = new ArrayList<>();
    for (int kind = kimLau ? -2 : 0; kind < 4; kind++) {
      if (kind == -1 && !hoangOc) {
        continue;
      }
      for (YearOmens y : omens) {
        if (y.folk().isEmpty()) {
          continue;
        }
        FolkAgeOmens o = y.folk().get();
        String label = QaContextBuilder.label(y.year(), ctx.currentYear());
        Optional<Passage> p =
            switch (kind) {
              case -2 ->
                  o.kimLau()
                      .flatMap(
                          k -> folkPassage(KnowledgeKey.folk(k), label, k.vi(), folk.kimLau(k)));
              case -1 ->
                  o.hoangOc()
                      .flatMap(
                          h ->
                              folkPassage(
                                  KnowledgeKey.folk(h),
                                  label,
                                  "Hoang Ốc " + h.vi(),
                                  folk.hoangOc(h)));
              case 0 ->
                  o.thaiTue().stream()
                      .findFirst()
                      .flatMap(
                          r -> folkPassage(KnowledgeKey.folk(r), label, r.vi(), folk.thaiTue(r)));
              case 1 ->
                  o.tamTai()
                      .flatMap(
                          t ->
                              folkPassage(
                                  KnowledgeKey.folk(t.position()),
                                  label,
                                  "Tam Tai " + t.position().vi(),
                                  folk.tamTai(t.position())));
              case 2 ->
                  o.sao()
                      .flatMap(
                          s ->
                              folkPassage(
                                  KnowledgeKey.folk(s),
                                  label,
                                  "sao chiếu mệnh " + s.vi(),
                                  folk.sao(s)));
              default ->
                  o.han()
                      .flatMap(
                          h ->
                              folkPassage(
                                  KnowledgeKey.folk(h), label, "hạn " + h.vi(), folk.han(h)));
            };
        p.filter(x -> folkPassages.stream().noneMatch(f -> f.key().equals(x.key())))
            .filter(x -> folkPassages.size() < MAX_FOLK_SNIPPETS)
            .ifPresent(folkPassages::add);
      }
    }
    return folkPassages;
  }

  /**
   * Adds {@code passages} not already used, in order, while they fit {@value #MAX_SNIPPETS}
   * snippets and {@value #MAX_SNIPPET_CHARS} characters; the new character count.
   */
  private static int addPassages(
      List<Passage> passages, List<String> snippets, List<String> keys, int chars) {
    int used = chars;
    for (Passage p : passages) {
      if (keys.contains(p.key())) {
        continue;
      }
      if (snippets.size() >= MAX_SNIPPETS || used + p.text().length() > MAX_SNIPPET_CHARS) {
        break;
      }
      used += p.text().length();
      snippets.add(p.text());
      keys.add(p.key());
    }
    return used;
  }

  private static Optional<Passage> folkPassage(
      KnowledgeKey key, String label, String name, Optional<String> text) {
    return text.map(
        t ->
            new Passage(
                key.value(),
                label
                    + ", theo cách xem tuổi dân gian, "
                    + name
                    + ": "
                    + t.replace("{", "").replace("}", "")));
  }

  /** A palace introduction key, {@code tuvi:palace=<P>} ({@link KnowledgeKey#palace}). */
  private static final java.util.regex.Pattern INTRO =
      java.util.regex.Pattern.compile("tuvi:palace=[A-Za-z]+");

  /** The intent of a question about the asker's own nature: Cung Mệnh is what it asks about. */
  private static final String SELF = "self";

  /**
   * The topic's computed verdict over tuổi trẻ, trung niên and về già in the knowledge base's words
   * (as the basic reading says it), with the approved way past a heavy hạn; empty when a frame is
   * missing.
   */
  private String lifeLine(ChartResult chart, QaTopic topic) {
    Trajectory t = Trajectory.of(LifeStageVerdict.of(chart.chart(), topic));
    String id = topic.name().toLowerCase(Locale.ROOT);
    Optional<String> sentence =
        TrajectoryTemplate.sentence(t, level -> frameText("lifestage_" + id + "_" + level.wire()));
    if (sentence.isEmpty()) {
      return "";
    }
    return TrajectoryTemplate.overcome(t, x -> frameText("lifestage_" + id + "_vuot_han"))
        .map(o -> sentence.get() + " " + o)
        .orElse(sentence.get());
  }

  /**
   * The knowledge-base answer for a first question: per palace the first hit of each of its lookup
   * chains (as for the prompt), composed and filtered like a model answer. Null when it cannot pass
   * the filter; the reason is logged as a rule name only.
   */
  private Fallback extractive(
      QaTopic topic, QaContext ctx, PromptKind kind, boolean keepMenh, String closing) {
    List<List<String>> byPalace = new ArrayList<>();
    List<List<String>> intros = new ArrayList<>();
    List<String> seen = new ArrayList<>();
    List<String> missed = new ArrayList<>();
    int found = 0;
    for (List<List<KnowledgeKey>> chains : ctx.palaceChains()) {
      List<String> own = new ArrayList<>();
      List<String> intro = new ArrayList<>();
      for (int c = 0; c < chains.size(); c++) {
        List<KnowledgeKey> chain = chains.get(c);
        // the palace's introduction (its first line) says what the palace means in general: it
        // counts as material but only fills an answer that is too short without it (eval
        // 2026-12-08: boilerplate)
        if (c == 0 && chain.size() == 1 && INTRO.matcher(chain.getFirst().value()).matches()) {
          Optional<String> text = knowledge.find(chain.getFirst(), LANG);
          if (text.isPresent()) {
            found++;
            intro.add(text.get().replace("{", "").replace("}", ""));
          } else {
            missed.add(chain.getFirst().value());
          }
          continue;
        }
        boolean hit = false;
        for (KnowledgeKey key : keepMenh ? chain : PassageRelevance.withoutGeneric(chain)) {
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
      intros.add(intro);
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
    FilterResult filtered =
        composeAndCheck(topic, ctx, byPalace, byYear, limits, keepMenh, closing);
    if (filtered instanceof FilterResult.Reject reject && "length".equals(reject.rule())) {
      // too short without the palace introductions and Mệnh: they fill in, after the star texts
      List<List<String>> filled = new ArrayList<>();
      for (int i = 0; i < byPalace.size(); i++) {
        List<String> pool = new ArrayList<>(byPalace.get(i));
        pool.addAll(intros.get(i));
        filled.add(pool);
      }
      filtered = composeAndCheck(topic, ctx, filled, byYear, limits, true, closing);
    }
    if (filtered == null) {
      return null;
    }
    if (filtered instanceof FilterResult.Reject reject) {
      LOG.info("qa extractive answer rejected topic={} rule={}", topic, reject.rule());
      return null;
    }
    return new Fallback(
        ((FilterResult.Pass) filtered).cleaned(),
        found > 0 ? AnswerSource.EXTRACTIVE : AnswerSource.FACTS);
  }

  /** The composed knowledge-base answer through the answer filter; null when nothing to say. */
  private static FilterResult composeAndCheck(
      QaTopic topic,
      QaContext ctx,
      List<List<String>> byPalace,
      List<List<String>> byYear,
      AnswerLimits limits,
      boolean keepMenh,
      String closing) {
    Optional<String> composed =
        ExtractiveAnswer.compose(topic, ctx, byPalace, byYear, limits, keepMenh, closing);
    return composed
        .map(text -> AnswerFilter.check(text, limits, ctx.askedYears(), verdictWords(ctx)))
        .orElse(null);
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
  private QaContext worded(QaContext ctx, QaTopic topic, boolean founder) {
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
          founderWording(topic, founder, generic)
              .or(() -> situated)
              .or(() -> frameText(generic))
              .map(TuviQaPlugin::clause)
              .orElse(y.outcomeVi());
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

  /**
   * A founder's Sự nghiệp year in business words ({@code verdict_sunghiep_<level>_lamchu}): the
   * generic line speaks of a job ("công việc giữ nhịp đều"; manual test 2026-12-13). Empty for
   * other topics, a job question, or when the frame is not served.
   */
  private Optional<String> founderWording(QaTopic topic, boolean founder, String generic) {
    return founder && topic == QaTopic.SuNghiep ? frameText(generic + "_lamchu") : Optional.empty();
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
  private record Timing(
      TimingIntent intent, int currentYear, Map<Integer, FlowLayer> layers, boolean inherited) {}

  /**
   * Each named year (any topic) reads that year's flow layer (1 July always lies in its lunar year;
   * this year reads today's); VanNam without one reads today's; anything else needs no daily call.
   * {@code inherited}: the years come from an earlier question of the thread, not this one.
   */
  private Timing timing(QaTopic topic, Birth birth, TimingIntent intent, boolean inherited) {
    return timing(topic, birth, intent, inherited, false);
  }

  /**
   * {@code folkDirect}: the question names a folk age omen ({@link FolkIntent}) but no year: it
   * reads today's layer for the year lines only ({@link QaContextBuilder} leaves it out of the
   * facts unless the topic is Vận năm).
   */
  private Timing timing(
      QaTopic topic, Birth birth, TimingIntent intent, boolean inherited, boolean folkDirect) {
    LocalDate today = clock.instant().atZone(VN).toLocalDate();
    List<Integer> years =
        intent.asksYears()
            ? intent.targetYears()
            : topic == QaTopic.VanNam || folkDirect ? List.of(today.getYear()) : List.of();
    Map<Integer, FlowLayer> layers = new LinkedHashMap<>();
    for (int y : years) {
      LocalDate date = y == today.getYear() ? today : LocalDate.of(y, 7, 1);
      layers.put(y, charts.daily(birth, date).facts().yearly());
    }
    return new Timing(intent, today.getYear(), layers, inherited);
  }

  /**
   * A follow-up that names no year ("tháng nào trong năm đó", "kể thêm đi") reads the years of the
   * latest earlier question that named some, so the model keeps that year's flow and verdict (eval
   * 2026-12-08: follow-ups lost their THỜI VẬN and were declined).
   */
  /** "năm đó", "năm ấy", "trong năm": the year of the earlier question. */
  private static final java.util.regex.Pattern BACK =
      dev.platform.reading.core.domain.qa.SafetyLexicon.word(
          "năm đó|năm ấy|năm này|trong năm|nam do|nam ay|nam nay ay|trong nam");

  private static boolean pointsBack(String question) {
    return BACK.matcher(QuestionNormalizer.matchForm(question == null ? "" : question)).find();
  }

  /**
   * A follow-up such as "còn 27" after a question that asked a year, spelled out for the model as
   * "còn 27 (năm 2027)": alone the model read it as an age or declined it (prod 2026-12-11).
   */
  private static String withBareYears(ChartContext facts, String question, List<Turn> history) {
    Timing own = facts.timing();
    if (own.intent().asksYears()) {
      return question;
    }
    for (Turn t : history.reversed()) {
      if (TimingIntent.detect(t.question(), own.currentYear()).asksYears()) {
        TimingIntent bare = TimingIntent.detectFollowUp(question, own.currentYear());
        if (!bare.asksYears()) {
          return question;
        }
        return question
            + " (năm "
            + String.join(", ", bare.targetYears().stream().map(String::valueOf).toList())
            + ")";
      }
    }
    return question;
  }

  private Timing followUpTiming(
      ChartContext facts, QaTopic topic, String question, List<Turn> history) {
    Timing own = facts.timing();
    // a "when" question has its own THỜI VẬN lines, unless it points back ("tháng nào trong năm
    // đó")
    if (own.intent().asksYears() || (own.intent().timing() && !pointsBack(question))) {
      return own;
    }
    for (Turn t : history.reversed()) {
      TimingIntent earlier = TimingIntent.detect(t.question(), own.currentYear());
      if (earlier.asksYears()) {
        // the thread asked a year: a bare "27" in this follow-up is a year too ("còn 27")
        TimingIntent bare = TimingIntent.detectFollowUp(question, own.currentYear());
        if (bare.asksYears()) {
          return timing(topic, facts.birth(), bare, false);
        }
        return timing(topic, facts.birth(), earlier, true);
      }
    }
    // a thread that asked about a folk omen without a year ("tuổi Tuất năm nào vào tam tai") keeps
    // this year's lines, so "vậy con nên làm gì" can still speak of them
    if (own.layers().isEmpty()
        && history.stream().anyMatch(t -> FolkIntent.detect(t.question()).direct())) {
      return timing(topic, facts.birth(), own.intent(), false, true);
    }
    return own;
  }
}
