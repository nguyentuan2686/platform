package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What a question of a thread is about, for evidence selection. A follow-up that names no subject
 * of its own ("Việc này về lâu dài có ổn không") is about the latest earlier question that named
 * one: its palaces and passages are selected from {@code selection}, the follow-up then that
 * question, so the follow-up's own palaces (if any) rank first under the palace cap. {@code
 * carried} is that earlier question (already cleaned by the pipeline), empty when none is carried.
 * {@code founder}: the selection asks about running one's own business (prod 2026-12-13: a founder
 * thread was answered in an employee's words).
 */
public record ThreadSubject(String selection, String carried, boolean founder) {

  public ThreadSubject {
    selection = selection == null ? "" : selection;
    carried = carried == null ? "" : carried;
  }

  /** "đây", "này", "đó", "ấy": the follow-up points back at what was asked before. */
  private static final Pattern REFERS = word("đây|này|đó|ấy");

  /** Self-employment, as opposed to a job ("hợp tác", "bán hàng" alone are not). */
  private static final List<Pattern> FOUNDER_ACCENTED =
      compile(
          "mở công ty|lập công ty|thành lập công ty|công ty riêng|kinh doanh|khởi nghiệp|làm chủ"
              + "|buôn bán|startup|start-up|mở quán|mở shop|mở cửa hàng|làm ăn riêng|làm riêng"
              + "|tự kinh doanh|góp vốn|mở xưởng|làm ăn");

  private static final List<Pattern> FOUNDER_FOLDED =
      compile(
          "mo cong ty|lap cong ty|thanh lap cong ty|cong ty rieng|kinh doanh|khoi nghiep|lam chu"
              + "|buon ban|startup|start-up|mo quan|mo shop|mo cua hang|lam an rieng|lam rieng"
              + "|tu kinh doanh|gop von|mo xuong|lam an");

  /** A first question, or a question that keeps its own subject. */
  public static ThreadSubject own(String question) {
    return new ThreadSubject(question, "", founder(question));
  }

  /**
   * {@code earlierQuestions}: the thread's earlier questions, oldest first. A follow-up keeps its
   * own subject when it names palaces, or asks about the asker's own nature without pointing back;
   * otherwise it carries the latest earlier question with palaces.
   */
  public static ThreadSubject of(String followUp, List<String> earlierQuestions) {
    String question = followUp == null ? "" : followUp;
    QuestionIntent.Match own = QuestionIntent.detect(question);
    if (!own.palaces().isEmpty() || ownNature(own, question)) {
      return own(question);
    }
    for (String earlier : earlierQuestions.reversed()) {
      if (earlier != null && !QuestionIntent.detect(earlier).palaces().isEmpty()) {
        String selection = question + " " + earlier;
        return new ThreadSubject(selection, earlier, founder(selection));
      }
    }
    return own(question);
  }

  /** Whether a subject from an earlier question is carried. */
  public boolean carries() {
    return !carried.isEmpty();
  }

  /** "Tính cách tôi thế nào": about the asker, not the earlier subject. */
  private static boolean ownNature(QuestionIntent.Match match, String question) {
    return "self".equals(match.primary())
        && !REFERS.matcher(QuestionNormalizer.matchForm(question)).find();
  }

  static boolean founder(String text) {
    String match = QuestionNormalizer.intentForm(text == null ? "" : text);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    return FOUNDER_ACCENTED.stream().anyMatch(p -> p.matcher(match).find())
        || FOUNDER_FOLDED.stream().anyMatch(p -> p.matcher(unaccented).find());
  }

  private static List<Pattern> compile(String alternatives) {
    return List.of(alternatives.split("\\|")).stream().map(p -> word(p)).toList();
  }
}
