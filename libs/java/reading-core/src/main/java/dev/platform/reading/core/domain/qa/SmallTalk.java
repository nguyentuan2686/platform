package dev.platform.reading.core.domain.qa;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Lines that ask nothing, shared by the reading sites: complaints about the answer, greetings and
 * small talk, keyboard noise. Each takes the question as given (any form); a site decides where in
 * its own order they apply (chat 2026-12-11: greetings and complaints got a full reading).
 */
public final class SmallTalk {

  private record Lexicon(List<Pattern> accented, List<Pattern> folded) {

    boolean matches(String question) {
      String match = QuestionNormalizer.intentForm(question == null ? "" : question);
      String unaccented = QuestionNormalizer.unaccentedWords(match);
      return accented.stream().anyMatch(p -> p.matcher(match).find())
          || folded.stream().anyMatch(p -> p.matcher(unaccented).find());
    }
  }

  /** Complaints and swearing about the answer or the site. */
  private static final Lexicon COMPLAINT =
      lexicon(
          "tào lao|nhảm|nhảm nhí|xàm|vớ vẩn|linh tinh|vô lý|bịa|bịa đặt|lừa đảo|dở hơi|mịa"
              + "|vãi|đm|đcm|vcl|vl|lạc đề|nói gì vậy|nói gì thế|chả hiểu gì|sai bét|toàn nói"
              + "|trả lời sai|trả lời gì|vô dụng|chán thế|chán quá",
          "tao lao|nham nhi|vo van|linh tinh|bia dat|lua dao|do hoi|dcm|vcl|lac de|noi gi vay"
              + "|noi gi the|cha hieu gi|sai bet|toan noi|tra loi sai|tra loi gi|vo dung|chan the"
              + "|chan qua");

  /** Greetings and small talk. The folded form leaves out bare "lo" (lo lắng) and "chao" (cháo). */
  private static final Lexicon GREETING =
      lexicon(
          "chào|xin chào|chào thầy|thầy ơi|hello|hi|alo|a lô|lô|helo|đang làm gì|làm gì đấy"
              + "|khỏe không|ăn cơm chưa|ngủ chưa|cảm ơn|cám ơn|thanks"
              + "|thank you|ok|oke|okay|haha|hihi|hehe|test|có ai không|ai đấy|how are you|hey"
              + "|whats up|good morning|good night",
          "xin chao|chao thay|thay oi|hello|alo|helo|dang lam gi|lam gi day"
              + "|an com chua|ngu chua|cam on|thanks|thank you|oke|okay|haha|hihi"
              + "|hehe|co ai khong|ai day|how are you|hey|whats up|good morning|good night");

  /**
   * One Vietnamese syllable typed without diacritics: an optional onset, one to three vowels and an
   * optional coda. "nam", "toi", "nghiep", "khuya" fit; "abc", "zya", "asdf", "how", "are" do not.
   */
  private static final Pattern SYLLABLE =
      Pattern.compile(
          "(?:ngh|ng|nh|ch|gh|gi|kh|ph|qu|th|tr|[bcdghklmnprstvx])?[aeiouy]{1,3}(?:ng|nh|ch|[cmnpt])?");

  /** A letter outside ASCII: the word was typed with Vietnamese diacritics (or is đ). */
  private static final Pattern NON_ASCII = Pattern.compile("[^\\x00-\\x7F]");

  private static final Pattern NOT_LETTER = Pattern.compile("[^\\p{L}]+");

  private SmallTalk() {}

  /** A complaint or swearing ("tào lao", "nói gì vậy"). */
  public static boolean complaint(String question) {
    return COMPLAINT.matches(question);
  }

  /** A greeting or small talk ("lô, đang làm gì đấy", "how are you"). */
  public static boolean greeting(String question) {
    return GREETING.matches(question);
  }

  /**
   * Keyboard noise or a non-Vietnamese line ("abc zya", "where are you from"): most words are no
   * Vietnamese syllable. Or one word repeated ("ê ê ê ê ê"): it fills more than half the line, at
   * least three times.
   */
  public static boolean noise(String question) {
    String match = QuestionNormalizer.intentForm(question == null ? "" : question);
    List<String> words = Arrays.stream(NOT_LETTER.split(match)).filter(w -> !w.isEmpty()).toList();
    if (words.isEmpty()) {
      return false;
    }
    long foreign =
        words.stream()
            .filter(w -> !NON_ASCII.matcher(w).find() && !SYLLABLE.matcher(w).matches())
            .count();
    if (foreign * 2 > words.size()) {
      return true;
    }
    long top =
        words.stream()
            .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()))
            .values()
            .stream()
            .mapToLong(Long::longValue)
            .max()
            .orElse(0);
    return top >= 3 && top * 2 > words.size();
  }

  private static Lexicon lexicon(String accented, String folded) {
    return new Lexicon(compile(accented), compile(folded));
  }

  private static List<Pattern> compile(String alternatives) {
    return Arrays.stream(alternatives.split("\\|")).map(SafetyLexicon::word).toList();
  }
}
