package dev.platform.reading.tuvi.adapter.out.llm;

import dev.platform.reading.core.application.llm.LlmCompletion;
import dev.platform.reading.core.application.llm.LlmMessage;
import dev.platform.reading.core.application.llm.LlmProviderPort;
import dev.platform.reading.core.application.llm.LlmRequest;
import dev.platform.reading.core.application.llm.LlmUnavailableException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Deterministic offline provider (default locally and in CI). Never calls the network. It reads the
 * last user message and echoes what is specific to the question: the {@code LÁ SỐ} line of the
 * topic's palace (not Mệnh), a {@code TƯ LIỆU} passage not about Mệnh, the first {@code THỜI VẬN}
 * line that is not a year's, and one sentence per year line ({@code Năm 2026 (năm nay): <what the
 * year does to the topic>}), so a question that names years passes the {@code years} filter rule;
 * it falls back to the first passage.
 */
public class FakeLlmProvider implements LlmProviderPort {

  private static final String TOPIC_PREFIX = "CHỦ ĐỀ:";
  private static final String CHART_HEADER = "LÁ SỐ:";
  private static final String TIMING_HEADER = "THỜI VẬN:";
  private static final String FACTS_HEADER = "TƯ LIỆU:";
  private static final String QUESTION_HEADER = "CÂU HỎI:";
  private static final String MENH = "Mệnh";
  private static final String YEAR_PREFIX = "Năm ";
  private static final String TOPIC_PART = "; với chuyện ";
  private static final String VERDICT_PREFIX = "KẾT LUẬN NĂM ";
  private static final String HISTORY_HEADER = "HỘI THOẠI TRƯỚC";
  private static final String EARLIER_ANSWER = "- Ta đáp: ";

  private final FakeMode mode;

  public FakeLlmProvider(FakeMode mode) {
    this.mode = mode;
  }

  @Override
  public String id() {
    return "fake";
  }

  @Override
  public boolean paid() {
    return false;
  }

  @Override
  public int dailyRequestLimit() {
    return Integer.MAX_VALUE;
  }

  /**
   * A phrasing request (application/phrasing): each item's draft back, marked "Ta xem thì", so a
   * preview shows the model path; null for any other request.
   */
  static String phrasing(LlmRequest request) {
    boolean isPhrasing =
        request.messages().stream()
            .anyMatch(m -> m.role() == LlmMessage.Role.SYSTEM && m.content().contains("BẢN NHÁP"));
    if (!isPhrasing) {
      return null;
    }
    String user =
        request.messages().stream()
            .filter(m -> m.role() == LlmMessage.Role.USER)
            .map(LlmMessage::content)
            .findFirst()
            .orElse("");
    StringBuilder out = new StringBuilder();
    String id = null;
    for (String line : user.split("\\R")) {
      if (line.startsWith("[") && line.contains("]")) {
        id = line.substring(1, line.indexOf(']'));
      } else if (line.startsWith("BẢN NHÁP: ") && id != null) {
        String draft = line.substring("BẢN NHÁP: ".length());
        out.append('[')
            .append(id)
            .append("] Ta xem thì ")
            .append(Character.toLowerCase(draft.charAt(0)))
            .append(draft.substring(1))
            .append('\n');
      }
    }
    return out.toString();
  }

  @Override
  public LlmCompletion complete(LlmRequest request) {
    if (mode == FakeMode.FAIL) {
      throw new LlmUnavailableException("fake provider in fail mode");
    }
    String text = answer(request);
    if (mode == FakeMode.UNSAFE) {
      text += " Con nên đi giải hạn ngay.";
    }
    int prompt = request.messages().stream().mapToInt(m -> tokens(m.content())).sum();
    return new LlmCompletion(text, id(), prompt, tokens(text));
  }

  private static String answer(LlmRequest request) {
    String phrased = phrasing(request);
    if (phrased != null) {
      return phrased;
    }
    String topic = "điều này";
    Map<String, List<String>> sections =
        Map.of(
            CHART_HEADER, new ArrayList<>(),
            TIMING_HEADER, new ArrayList<>(),
            FACTS_HEADER, new ArrayList<>());
    String section = "";
    List<String> earlier = new ArrayList<>();
    String user =
        request.messages().stream()
            .filter(m -> m.role() == LlmMessage.Role.USER)
            .reduce((a, b) -> b)
            .map(LlmMessage::content)
            .orElse("");
    for (String raw : user.split("\\R")) {
      String line = raw.strip();
      if (line.startsWith(TOPIC_PREFIX)) {
        topic = line.substring(TOPIC_PREFIX.length()).strip();
        section = "";
      } else if (sections.containsKey(line)) {
        section = line;
      } else if (line.startsWith(QUESTION_HEADER) || line.startsWith(HISTORY_HEADER)) {
        section = "";
      } else if (line.startsWith(EARLIER_ANSWER)) {
        earlier.add(line.substring(EARLIER_ANSWER.length()));
      } else if (sections.containsKey(section) && line.startsWith("- ")) {
        sections.get(section).add(line.substring(2).strip());
      }
    }
    List<String> facts = new ArrayList<>();
    notAboutMenh(sections.get(CHART_HEADER)).ifPresent(facts::add);
    notAboutMenh(sections.get(FACTS_HEADER)).ifPresent(facts::add);
    if (facts.isEmpty() && !sections.get(FACTS_HEADER).isEmpty()) {
      facts.add(sections.get(FACTS_HEADER).getFirst());
    }
    // a year's line ("Năm 2026 (năm nay): ...; với chuyện X: ...") becomes that year's paragraph
    List<String> years = new ArrayList<>();
    List<String> timing = new ArrayList<>();
    for (String t : sections.get(TIMING_HEADER)) {
      if (t.startsWith(VERDICT_PREFIX) && t.contains(" – ")) {
        // "KẾT LUẬN NĂM 2026: thuận – <outcome> (điểm 7/10; lý do: ...)": the year's sentence opens
        // with it
        String year = t.substring(VERDICT_PREFIX.length(), t.indexOf(':'));
        String outcome = t.substring(t.indexOf(" – ") + 3);
        int why = outcome.indexOf(" (điểm ");
        String said = why < 0 ? outcome : outcome.substring(0, why);
        for (int i = 0; i < years.size(); i++) {
          String y = years.get(i);
          if (y.startsWith(YEAR_PREFIX + year)) {
            years.set(i, y.substring(0, y.indexOf(": ") + 2) + said);
          }
        }
      } else if (t.startsWith(YEAR_PREFIX) && t.contains(": ")) {
        String label = t.substring(0, t.indexOf(": "));
        int topicPart = t.lastIndexOf(TOPIC_PART);
        String about = topicPart < 0 ? t.substring(label.length() + 2) : t.substring(topicPart + 2);
        years.add(label + ": " + about);
      } else {
        timing.add(t);
      }
    }
    timing.stream().findFirst().ifPresent(t -> facts.add("Về thời vận, " + t));
    // At least 150 characters even without facts, so it passes the PAID answer limits.
    List<String> parts = new ArrayList<>();
    parts.add("Con hỏi về " + topic + ", ta xem lá số của con thì thấy thế này.");
    facts.forEach(f -> parts.add(sentence(f)));
    years.forEach(y -> parts.add(sentence(y)));
    parts.add("Con cứ bình tâm mà làm, việc gì cũng có thời của nó.");
    parts.add(
        "Điều nào hợp với con thì con giữ lấy, điều nào chưa hợp thì con cứ để đó mà ngẫm thêm.");
    if (earlier.isEmpty()) {
      return String.join(" ", parts);
    }
    // a follow-up says only what the thread has not (ThreadRepeat): a numbered opener, year
    // paragraphs tagged with the turn, nothing an earlier answer already said
    int turn = earlier.size();
    String said = String.join(" ", earlier);
    List<String> fresh = new ArrayList<>();
    fresh.add(
        "Ta nói thêm ở lượt hỏi tiếp thứ " + turn + " của con về " + topic + ", điều chưa kể.");
    facts.stream()
        .map(FakeLlmProvider::sentence)
        .filter(f -> !said.contains(f))
        .forEach(fresh::add);
    for (String y : years) {
      int colon = y.indexOf(": ");
      fresh.add(sentence(y.substring(0, colon) + ", lượt " + turn + y.substring(colon)));
    }
    return String.join(" ", fresh);
  }

  private static Optional<String> notAboutMenh(List<String> lines) {
    return lines.stream().filter(l -> !l.contains(MENH)).findFirst();
  }

  private static String sentence(String text) {
    return text.endsWith(".") ? text : text + ".";
  }

  private static int tokens(String text) {
    return Math.max(1, text.length() / 4);
  }
}
