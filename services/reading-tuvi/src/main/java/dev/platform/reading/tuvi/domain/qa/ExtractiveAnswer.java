package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.core.domain.qa.AnswerLimits;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The answer compiled from the knowledge base when no model can answer: a fixed Vietnamese template
 * over the same context the prompt uses. The disclaimer is not part of the text (it is sent apart,
 * as for any answer).
 *
 * <p>No asked year: a lead-in naming the topic, then per palace its major stars (Tuần/Triệt) and up
 * to {@value #MAX_SNIPPETS_PER_PALACE} snippets, then the yearly fact (Vận năm) and the timing
 * lines.
 *
 * <p>Asked years (as the model is told to answer): a lead-in naming the topic and the years, one
 * general sentence (the topic's own palace), then one paragraph per year opening with its label
 * ({@code Năm 2026 (năm nay): ...}): its lưu niên, đại hạn and the year's Tứ Hóa that land on the
 * topic's palaces, with the snippet that explains each; the other palaces follow as background.
 *
 * <p>Fitting {@link AnswerLimits#max()}: the frame is cut from the end first (timing lines, then
 * background palaces); the year paragraphs and the general sentence are never cut. Snippets are
 * then added while they fit, one round per snippet rank: years first, then the topic's palaces,
 * Mệnh last. A snippet that breaks a content rule of {@link AnswerFilter} on its own is skipped.
 */
public final class ExtractiveAnswer {

  static final int MAX_SNIPPETS_PER_PALACE = 3;
  private static final int MIN_PALACES = 2;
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
      parts.add(head);
      parts.addAll(chosen);
      return String.join(" ", parts);
    }
  }

  private ExtractiveAnswer() {}

  /** Without year snippets. */
  public static Optional<String> compose(
      QaTopic topic, QaContext ctx, List<List<String>> snippets, AnswerLimits limits) {
    return compose(topic, ctx, snippets, List.of(), limits);
  }

  /**
   * {@code snippets.get(i)} are the knowledge texts of {@code ctx.facts().get(i)}, in lookup order;
   * {@code yearSnippets.get(i)} those of {@code ctx.years().get(i)} (one per hit). Empty when there
   * is no palace to talk about.
   */
  public static Optional<String> compose(
      QaTopic topic,
      QaContext ctx,
      List<List<String>> snippets,
      List<List<String>> yearSnippets,
      AnswerLimits limits) {
    List<PalaceFact> facts = ctx.facts();
    if (facts.isEmpty()) {
      return Optional.empty();
    }
    boolean asked = !ctx.askedYears().isEmpty() && !ctx.years().isEmpty();
    List<Block> blocks = new ArrayList<>();
    List<Block> priority = new ArrayList<>();
    String lead;
    if (asked) {
      lead =
          "Con hỏi về chuyện "
              + topic.labelVi()
              + " trong "
              + joinVi(ctx.years().stream().map(y -> lower(y.label())).toList())
              + ", ta xem lá số của con như sau.";
      // the general part: the topic's own palace (after Mệnh when there is one), one snippet at
      // most, so the years come right after it
      int general = facts.size() > 1 ? 1 : 0;
      Block generalBlock =
          new Block(header(facts.get(general)), first(pool(snippets, general)), false);
      blocks.add(generalBlock);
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
      if (render(lead, blocks, List.of()).length() > limits.max()) {
        // too long for this kind even bare: the đại hạn goes, every year stays
        for (int i = 0; i < years.size(); i++) {
          Block shorter =
              new Block(yearHead(ctx.years(), i, topic, false), years.get(i).pool, false);
          blocks.set(blocks.indexOf(years.get(i)), shorter);
          years.set(i, shorter);
        }
      }
      priority.addAll(years);
      priority.add(generalBlock);
      fill(lead, blocks, priority, List.of(), limits);
      // background palaces only after the years are filled, and only with a snippet of their own
      for (int i = 0; i < facts.size(); i++) {
        if (i == general) {
          continue;
        }
        Block b = new Block(header(facts.get(i)), pool(snippets, i), true);
        blocks.add(b);
        fill(lead, blocks, List.of(b), List.of(), limits);
        if (b.chosen.isEmpty()) {
          blocks.remove(b);
        }
      }
      return Optional.of(render(lead, blocks, List.of()));
    } else {
      lead = "Con hỏi về chuyện " + topic.labelVi() + ", ta xem lá số của con như sau.";
      List<Block> palaces = new ArrayList<>();
      for (int i = 0; i < facts.size(); i++) {
        palaces.add(new Block(header(facts.get(i)), pool(snippets, i), i >= MIN_PALACES));
      }
      blocks.addAll(palaces);
      for (YearFact y : ctx.years()) {
        blocks.add(new Block(y.label() + " " + y.flow() + ".", List.of(), false));
      }
      // the topic's palaces (index 1..) before Mệnh (index 0)
      priority.addAll(palaces.subList(1, palaces.size()));
      priority.add(palaces.get(0));
    }
    List<String> timing = new ArrayList<>(ctx.timing());

    // frame first: drop timing lines, then droppable palaces from the end, until it fits
    while (render(lead, blocks, timing).length() > limits.max()) {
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

    fill(lead, blocks, priority, timing, limits);
    return Optional.of(render(lead, blocks, timing));
  }

  /** Adds snippets to {@code priority}'s blocks, one round per rank, while the text fits. */
  private static void fill(
      String lead,
      List<Block> blocks,
      List<Block> priority,
      List<String> timing,
      AnswerLimits limits) {
    for (int rank = 0; rank < MAX_SNIPPETS_PER_PALACE; rank++) {
      for (Block b : priority) {
        if (rank >= b.pool.size()) {
          continue;
        }
        String snippet = b.pool.get(rank).strip();
        if (snippet.isEmpty() || AnswerFilter.contentRule(snippet).isPresent()) {
          continue;
        }
        b.chosen.add(snippet);
        if (render(lead, blocks, timing).length() > limits.max()) {
          b.chosen.removeLast();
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
    if (f.tuan()) {
      sb.append(", gặp Tuần");
    }
    if (f.triet()) {
      sb.append(", gặp Triệt");
    }
    return sb.append('.').toString();
  }

  /**
   * {@code Năm 2026 (năm nay): lưu niên ở cung X, đại hạn ở cung Y (2020–2029). Với chuyện tình
   * duyên, Thái Dương Hóa Kỵ vào cung Phu Thê.}
   */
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

  /** {@code a}, {@code a và b}, {@code a, b và c}. */
  private static String joinVi(List<String> parts) {
    if (parts.size() <= 1) {
      return String.join("", parts);
    }
    return String.join(", ", parts.subList(0, parts.size() - 1)) + " và " + parts.getLast();
  }

  private static String lower(String label) {
    return Character.toLowerCase(label.charAt(0)) + label.substring(1);
  }

  private static String render(String lead, List<Block> blocks, List<String> timing) {
    List<String> parts = new ArrayList<>();
    parts.add(lead);
    blocks.forEach(b -> parts.add(b.text()));
    if (!timing.isEmpty()) {
      parts.add("Về thời điểm: " + String.join("; ", timing) + ".");
    }
    return String.join(PARAGRAPH, parts);
  }
}
