package dev.platform.reading.tuvi.domain.qa;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The answer compiled from the knowledge base when no model can answer: a fixed Vietnamese template
 * over the same context the prompt uses. Lead-in naming the topic, then per palace its major stars
 * (Tuần/Triệt) and up to {@value #MAX_SNIPPETS_PER_PALACE} snippets, then the yearly fact and the
 * timing lines. The disclaimer is not part of the text (it is sent apart, as for any answer).
 *
 * <p>Fitting {@link AnswerLimits#max()}: the frame (lead-in, palace lines, year, timing) is cut
 * from the end first (timing lines, then palaces after the first two); snippets are then added
 * while they fit, the topic's own palaces before Mệnh, one round per snippet rank. A snippet that
 * breaks a content rule of {@link AnswerFilter} on its own is skipped.
 */
public final class ExtractiveAnswer {

  static final int MAX_SNIPPETS_PER_PALACE = 3;
  private static final int MIN_PALACES = 2;
  private static final String PARAGRAPH = "\n\n";

  private ExtractiveAnswer() {}

  /**
   * {@code snippets.get(i)} are the knowledge texts of {@code ctx.facts().get(i)}, in lookup order.
   * Empty when there is no palace to talk about.
   */
  public static Optional<String> compose(
      QaTopic topic, QaContext ctx, List<List<String>> snippets, AnswerLimits limits) {
    List<PalaceFact> facts = ctx.facts();
    if (facts.isEmpty()) {
      return Optional.empty();
    }
    String lead = "Con hỏi về chuyện " + topic.labelVi() + ", ta xem lá số của con như sau.";
    List<String> headers = new ArrayList<>(facts.stream().map(ExtractiveAnswer::header).toList());
    Optional<String> yearly = ctx.yearlyFact().map(y -> y + ".");
    List<String> timing = new ArrayList<>(ctx.timing());
    List<List<String>> chosen = new ArrayList<>();
    headers.forEach(h -> chosen.add(new ArrayList<>()));

    // frame first: drop timing lines, then palaces from the end, until it fits
    while (render(lead, headers, chosen, yearly, timing).length() > limits.max()) {
      if (timing.size() > 1) {
        timing.removeLast();
      } else if (headers.size() > MIN_PALACES) {
        headers.removeLast();
        chosen.removeLast();
      } else if (!timing.isEmpty()) {
        timing.removeLast();
      } else {
        break;
      }
    }

    // snippets by rank: the topic's palaces (index 1..) before Mệnh (index 0)
    List<Integer> order = new ArrayList<>();
    for (int i = 1; i < headers.size(); i++) {
      order.add(i);
    }
    order.add(0);
    for (int rank = 0; rank < MAX_SNIPPETS_PER_PALACE; rank++) {
      for (int i : order) {
        List<String> own = i < snippets.size() ? snippets.get(i) : List.of();
        if (rank >= own.size()) {
          continue;
        }
        String snippet = own.get(rank).strip();
        if (snippet.isEmpty() || AnswerFilter.contentRule(snippet).isPresent()) {
          continue;
        }
        chosen.get(i).add(snippet);
        if (render(lead, headers, chosen, yearly, timing).length() > limits.max()) {
          chosen.get(i).removeLast();
        }
      }
    }
    return Optional.of(render(lead, headers, chosen, yearly, timing));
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

  private static String render(
      String lead,
      List<String> headers,
      List<List<String>> chosen,
      Optional<String> yearly,
      List<String> timing) {
    List<String> parts = new ArrayList<>();
    parts.add(lead);
    for (int i = 0; i < headers.size(); i++) {
      List<String> palace = new ArrayList<>();
      palace.add(headers.get(i));
      palace.addAll(chosen.get(i));
      parts.add(String.join(" ", palace));
    }
    yearly.ifPresent(parts::add);
    if (!timing.isEmpty()) {
      parts.add("Về thời điểm: " + String.join("; ", timing) + ".");
    }
    return String.join(PARAGRAPH, parts);
  }
}
