package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.core.domain.qa.AnswerLimits;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The answer compiled from the knowledge base when no model can answer: a fixed Vietnamese template
 * over the same context the prompt uses, short and verdict first. The disclaimer is not part of the
 * text (it is sent apart, as for any answer).
 *
 * <p>Asked years: one paragraph per year opening with its label and computed verdict ({@code Năm
 * 2026 (năm nay): tình duyên của con thuận, vì ...}), then one sentence on the topic's own palace,
 * then the other palaces of the topic only when a snippet of their own fits.
 *
 * <p>No asked year: the topic's life-stage verdict ({@link QaContext#lifeLine}) when there is one,
 * then the topic's palaces with their stars (Tuần/Triệt) and up to {@value
 * #MAX_SNIPPETS_PER_PALACE} snippets, then this year's flow (Vận năm) and the timing lines.
 *
 * <p>Cung Mệnh is left out unless it is the only palace or {@code keepMenh} (the question is about
 * the asker's own nature). The text is kept under {@value #MAX_CHARS} characters (or the kind's
 * limit when lower): the frame is cut from the end first (timing lines, then the other palaces);
 * the verdicts are never cut. Snippets are then added while they fit, one round per snippet rank:
 * years first, then the palaces in order. A snippet that breaks a content rule of {@link
 * AnswerFilter} on its own is skipped. {@code closing} (a caution line) always ends the text.
 */
public final class ExtractiveAnswer {

  static final int MAX_SNIPPETS_PER_PALACE = 3;

  /** A fallback answer stays short (eval 2026-12-08: the long template read as boilerplate). */
  static final int MAX_CHARS = 750;

  private static final String MENH = "Mệnh";
  private static final String PARAGRAPH = "\n\n";

  /** One paragraph: a fixed head, the snippets it may take, those chosen. */
  private static final class Block {
    final String head;
    final List<String> pool;
    final List<String> chosen = new ArrayList<>();
    final boolean droppable;

    Block(String head, List<String> pool, boolean droppable) {
      this.head = head;
      this.pool = pool;
      this.droppable = droppable;
    }

    String text() {
      List<String> parts = new ArrayList<>();
      if (!head.isEmpty()) {
        parts.add(head);
      }
      parts.addAll(chosen);
      return String.join(" ", parts);
    }
  }

  private ExtractiveAnswer() {}

  /** Without year snippets, Mệnh left out, no closing line. */
  public static Optional<String> compose(
      QaTopic topic, QaContext ctx, List<List<String>> snippets, AnswerLimits limits) {
    return compose(topic, ctx, snippets, List.of(), limits, false, "");
  }

  /** Mệnh left out, no closing line. */
  public static Optional<String> compose(
      QaTopic topic,
      QaContext ctx,
      List<List<String>> snippets,
      List<List<String>> yearSnippets,
      AnswerLimits limits) {
    return compose(topic, ctx, snippets, yearSnippets, limits, false, "");
  }

  /**
   * {@code snippets.get(i)} are the knowledge texts of {@code ctx.facts().get(i)}, in lookup order
   * (palace introductions already left out by the caller); {@code yearSnippets.get(i)} those of
   * {@code ctx.years().get(i)} (one per hit). Empty when there is no palace to talk about.
   */
  public static Optional<String> compose(
      QaTopic topic,
      QaContext ctx,
      List<List<String>> snippets,
      List<List<String>> yearSnippets,
      AnswerLimits limits,
      boolean keepMenh,
      String closing) {
    List<PalaceFact> facts = ctx.facts();
    if (facts.isEmpty()) {
      return Optional.empty();
    }
    int max = Math.min(limits.max(), MAX_CHARS);
    List<Integer> shown = new ArrayList<>();
    for (int i = 0; i < facts.size(); i++) {
      if (keepMenh || !facts.get(i).palaceNameVi().equals(MENH)) {
        shown.add(i);
      }
    }
    if (shown.isEmpty()) {
      shown.add(0);
    }
    String end = closing == null ? "" : closing.strip();
    boolean asked = !ctx.askedYears().isEmpty() && !ctx.years().isEmpty();
    List<Block> blocks = new ArrayList<>();
    List<Block> priority = new ArrayList<>();
    if (asked) {
      List<Block> years = new ArrayList<>();
      for (int i = 0; i < ctx.years().size(); i++) {
        Block b =
            new Block(
                yearHead(ctx.years(), i, topic, newDecade(ctx.years(), i)),
                pool(yearSnippets, i),
                false);
        years.add(b);
        blocks.add(b);
      }
      if (render(blocks, List.of(), end).length() > max) {
        // too long even bare: the đại hạn goes, every year stays
        for (int i = 0; i < years.size(); i++) {
          Block shorter =
              new Block(yearHead(ctx.years(), i, topic, false), years.get(i).pool, false);
          blocks.set(blocks.indexOf(years.get(i)), shorter);
          years.set(i, shorter);
        }
      }
      // the topic's own palace in one sentence, after the verdicts
      int general = shown.getFirst();
      Block generalBlock =
          new Block(header(facts.get(general)), first(pool(snippets, general)), true);
      blocks.add(generalBlock);
      if (render(blocks, List.of(), end).length() > max) {
        blocks.remove(generalBlock);
      } else {
        priority.add(generalBlock);
      }
      priority.addAll(0, years);
      fill(blocks, priority, List.of(), end, max);
      // other palaces only after the years are filled, and only with a snippet of their own
      for (int i : shown.subList(1, shown.size())) {
        Block b = new Block(header(facts.get(i)), pool(snippets, i), true);
        blocks.add(b);
        fill(blocks, List.of(b), List.of(), end, max);
        if (b.chosen.isEmpty()) {
          blocks.remove(b);
        }
      }
      return Optional.of(voiced(topic, render(blocks, List.of(), end)));
    }
    if (!ctx.lifeLine().isEmpty()) {
      blocks.add(new Block(ctx.lifeLine(), List.of(), false));
    }
    List<Block> palaces = new ArrayList<>();
    for (int n = 0; n < shown.size(); n++) {
      int i = shown.get(n);
      palaces.add(new Block(header(facts.get(i)), pool(snippets, i), n > 0));
    }
    blocks.addAll(palaces);
    for (YearFact y : ctx.years()) {
      blocks.add(new Block(y.label() + " " + y.flow() + ".", List.of(), false));
    }
    priority.addAll(palaces);
    List<String> timing = new ArrayList<>(ctx.timing());

    // frame first: drop timing lines, then droppable palaces from the end, until it fits
    while (render(blocks, timing, end).length() > max) {
      Optional<Block> last = blocks.reversed().stream().filter(b -> b.droppable).findFirst();
      if (timing.size() > 1) {
        timing.removeLast();
      } else if (last.isPresent()) {
        blocks.remove(last.get());
        priority.remove(last.get());
      } else if (!timing.isEmpty()) {
        timing.removeLast();
      } else {
        break;
      }
    }
    fill(blocks, priority, timing, end, max);
    return Optional.of(voiced(topic, render(blocks, timing, end)));
  }

  private static final java.util.regex.Pattern VOICE =
      dev.platform.reading.core.domain.qa.SafetyLexicon.word("con");

  /**
   * Lão Thiên Cơ speaks to "con": a text whose verdicts and snippets never say it gets a short
   * lead-in naming the topic (past {@link #MAX_CHARS} if need be; the answer limits leave room).
   */
  private static String voiced(QaTopic topic, String text) {
    if (VOICE.matcher(text.toLowerCase(java.util.Locale.ROOT)).find()) {
      return text;
    }
    return "Về chuyện " + topic.labelVi() + ", ta xem lá số của con như sau." + PARAGRAPH + text;
  }

  /** Adds snippets to {@code priority}'s blocks, one round per rank, while the text fits. */
  private static void fill(
      List<Block> blocks, List<Block> priority, List<String> timing, String end, int max) {
    List<String> used = new ArrayList<>();
    blocks.forEach(b -> used.addAll(b.chosen));
    for (int rank = 0; rank < MAX_SNIPPETS_PER_PALACE; rank++) {
      for (Block b : priority) {
        if (rank >= b.pool.size()) {
          continue;
        }
        String snippet = b.pool.get(rank).strip();
        if (snippet.isEmpty()
            || used.contains(snippet)
            || b.chosen.contains(snippet)
            || AnswerFilter.contentRule(snippet).isPresent()) {
          continue;
        }
        b.chosen.add(snippet);
        if (render(blocks, timing, end).length() > max) {
          b.chosen.removeLast();
        } else {
          used.add(snippet);
        }
      }
    }
  }

  /** The first snippet that passes the content rules alone, or none. */
  private static List<String> first(List<String> pool) {
    return pool.stream()
        .filter(s -> !s.isBlank() && AnswerFilter.contentRule(s).isEmpty())
        .limit(1)
        .toList();
  }

  /** {@code Cung <name> có <stars>[, gặp Tuần][, gặp Triệt].} or {@code ... vô chính diệu ...}. */
  static String header(PalaceFact f) {
    StringBuilder sb = new StringBuilder("Cung ").append(f.palaceNameVi());
    if (f.stars().isEmpty()) {
      sb.append(" vô chính diệu");
    } else {
      sb.append(" có ").append(String.join(", ", f.stars()));
    }
    if (!f.mutagenMinors().isEmpty()) {
      sb.append(", sao phụ ").append(String.join(", ", f.mutagenMinors()));
    }
    if (f.tuan()) {
      sb.append(", gặp Tuần");
    }
    if (f.triet()) {
      sb.append(", gặp Triệt");
    }
    return sb.append('.').toString();
  }

  /** The đại hạn is said for the first year and again only when it changes. */
  private static boolean newDecade(List<YearFact> years, int i) {
    return i == 0 || !years.get(i).decade().equals(years.get(i - 1).decade());
  }

  /**
   * The head of year {@code i}: with a verdict, its outcome in plain words and at most one "vì"
   * fact (none when nothing scored); a year with the same outcome as the year before says "vẫn
   * <level> như năm <year>" instead of the same sentence again, and drops a reason already given.
   */
  static String yearHead(List<YearFact> years, int i, QaTopic topic, boolean withDecade) {
    YearFact y = years.get(i);
    if (y.verdict() == null) {
      return flowHead(y, topic, withDecade);
    }
    YearFact prev = i > 0 && years.get(i - 1).verdict() != null ? years.get(i - 1) : null;
    boolean same = prev != null && prev.outcomeVi().equals(y.outcomeVi());
    StringBuilder sb = new StringBuilder(y.label()).append(": ");
    if (same) {
      sb.append("vẫn ")
          .append(y.verdict().level().wordVi())
          .append(" như năm ")
          .append(prev.year());
    } else {
      sb.append(y.outcomeVi());
    }
    String because = because(y);
    if (!because.isEmpty() && !(same && because.equals(because(prev)))) {
      sb.append(", vì ").append(because);
    }
    return sb.append('.').toString();
  }

  /** The strongest scored fact of the year's verdict, empty when none scored. */
  private static String because(YearFact y) {
    return y.verdict().reasons().stream()
        .filter(r -> !"none".equals(r.code()))
        .map(YearlyVerdict.Reason::factVi)
        .findFirst()
        .orElse("");
  }

  /** The year's flow when it has no verdict (an older context, or a year not asked). */
  private static String flowHead(YearFact y, QaTopic topic, boolean withDecade) {
    StringBuilder sb =
        new StringBuilder(y.label()).append(": lưu niên ở cung ").append(y.flowPalaceVi());
    if (withDecade && !y.decade().isEmpty()) {
      sb.append(", ").append(y.decade());
    }
    sb.append(". Với chuyện ").append(topic.labelVi()).append(", ");
    sb.append(
        y.hits().isEmpty()
            ? "năm này không có sao Tứ Hóa nào vào cung của chủ đề, nền lá số vẫn là chính"
            : y.hitsText());
    return sb.append('.').toString();
  }

  private static List<String> pool(List<List<String>> all, int i) {
    return i < all.size() ? all.get(i) : List.of();
  }

  private static String render(List<Block> blocks, List<String> timing, String end) {
    List<String> parts = new ArrayList<>();
    blocks.forEach(b -> parts.add(b.text()));
    if (!timing.isEmpty()) {
      parts.add("Về thời điểm: " + String.join("; ", timing) + ".");
    }
    if (!end.isEmpty()) {
      parts.add(end);
    }
    return String.join(PARAGRAPH, parts);
  }
}
