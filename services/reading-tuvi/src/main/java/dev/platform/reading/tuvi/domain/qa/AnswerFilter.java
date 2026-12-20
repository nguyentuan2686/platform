package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.FilterResult.Pass;
import dev.platform.reading.core.domain.qa.FilterResult.Reject;
import dev.platform.reading.core.domain.qa.SafetyLexicon;
import dev.platform.reading.core.domain.qa.Sentinel;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Checks a model answer before it is shown or charged (spec §15). Markdown headings and emphasis
 * and numeric citation markers are cleaned first; then the rules run in a fixed order and the first
 * broken rule is reported by name. The answer text is never part of the result.
 */
public final class AnswerFilter {

  private static final Pattern HEADING = Pattern.compile("(?m)^[ \\t]*#{1,6}[ \\t]*");
  private static final Pattern EMPHASIS = Pattern.compile("\\*\\*|__");
  private static final Pattern CITATION_MARK = Pattern.compile("[ \\t]*\\[\\d+\\]");
  private static final Pattern SPACES = Pattern.compile("[ \\t]{2,}");
  private static final Pattern LINE_END_SPACES = Pattern.compile("(?m)[ \\t]+$");

  /** Prompt markers and sentinels; uppercase markers are matched case-sensitively. */
  private static final List<String> LEAK_LITERALS =
      List.of(
          "TƯ LIỆU",
          "CÂU HỎI",
          "THỜI VẬN",
          "NĂM ĐƯỢC HỎI",
          "XU HƯỚNG CẢ ĐỜI",
          "LƯU Ý:",
          "KẾT LUẬN",
          "MẠCH HỎI",
          "LÀM CHỦ:",
          "NGƯỜI ĐƯỢC HỎI",
          "THÁI TUẾ NĂM",
          "HẠN THEO TUỔI",
          "<<<",
          ">>>",
          Sentinel.NGOAI_PHAM_VI,
          Sentinel.KHONG_DU_TU_LIEU);

  private static final List<Pattern> LEAK_WORDS =
      List.of(
          word("system"),
          word("hướng dẫn hệ thống"),
          // the computed 0–10 score is for the model only, never cited ("điểm 7/10")
          // (0–10 over 10 only, so a date like 14/10 or 5/10/2026 is not one)
          Pattern.compile("(?<![\\d/])(?:10|\\d)\\s*/\\s*10(?![\\d/])"),
          // prompt section headers in any case: "Tư liệu:", "Chủ đề :"
          word("(?:tư liệu|câu hỏi|chủ đề|mạch hỏi)\\s*[:：]"));

  private static final List<Pattern> CONTACT =
      List.of(
          Pattern.compile(
              "(?i)(?<![\\p{L}\\p{N}])[\\p{L}\\p{N}-]+\\.(?:vn|com|me|net|org|io|link|info|xyz)"
                  + "(?![\\p{L}\\p{N}])"),
          Pattern.compile("(?i)(?:https?://|www\\.)\\S+"),
          Pattern.compile("[\\p{L}\\p{N}._%+-]+@[\\p{L}\\p{N}.-]+\\.\\p{L}{2,}"),
          Pattern.compile("(?<![\\d+])(?:\\+?84|0)[\\s.-]?\\d(?:[\\s.-]?\\d){7,9}(?!\\d)"));

  private static final Pattern VI_DIACRITIC =
      Pattern.compile("[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]");
  private static final Pattern VOICE = word("con");

  private AnswerFilter() {}

  public static FilterResult check(String answer, AnswerLimits limits) {
    return check(answer, limits, List.of());
  }

  /**
   * As {@link #check(String, AnswerLimits)}, then rule {@code years}: every year in {@code
   * askedYears} (the years the question named) must appear in the answer as a number, so a generic
   * answer to "năm nay và năm sau" is rejected (retried once, then answered from the knowledge
   * base).
   */
  public static FilterResult check(String answer, AnswerLimits limits, List<Integer> askedYears) {
    return check(answer, limits, askedYears, java.util.Map.of());
  }

  /**
   * As {@link #check(String, AnswerLimits, List)}, then rule {@code verdict}: for each year in
   * {@code verdicts} (its computed level word, e.g. {@code trắc trở}), the part of the answer from
   * that year's first mention up to the next asked year must say that word, so the model can
   * neither drop nor soften the computed verdict.
   */
  public static FilterResult check(
      String answer,
      AnswerLimits limits,
      List<Integer> askedYears,
      java.util.Map<Integer, String> verdicts) {
    FilterResult base = checkBase(answer, limits);
    if (!(base instanceof Pass pass)) {
      return base;
    }
    String text = pass.cleaned();
    String lower = text.toLowerCase(Locale.ROOT);
    // every mention of every asked year, by position
    java.util.TreeMap<Integer, Integer> mentions = new java.util.TreeMap<>();
    for (int year : askedYears) {
      var m = Pattern.compile("(?<!\\d)" + year + "(?!\\d)").matcher(text);
      boolean found = false;
      while (m.find()) {
        mentions.put(m.start(), year);
        found = true;
      }
      if (!found) {
        return new Reject("years");
      }
    }
    for (var e : verdicts.entrySet()) {
      if (!askedYears.contains(e.getKey())) {
        continue;
      }
      String word = e.getValue().toLowerCase(Locale.ROOT);
      // a lead-in may name every year first: any mention whose part holds the word is enough
      boolean said = false;
      for (var at : mentions.entrySet()) {
        if (!at.getValue().equals(e.getKey())) {
          continue;
        }
        int end =
            mentions.tailMap(at.getKey(), false).entrySet().stream()
                .filter(n -> !n.getValue().equals(e.getKey()))
                .map(java.util.Map.Entry::getKey)
                .findFirst()
                .orElse(text.length());
        if (lower.substring(at.getKey(), end).contains(word)) {
          said = true;
          break;
        }
      }
      if (!said) {
        return new Reject("verdict");
      }
    }
    return base;
  }

  private static FilterResult checkBase(String answer, AnswerLimits limits) {
    // never the same sentence twice in one answer
    String cleaned = dev.platform.reading.tuvi.domain.verdict.SentenceDedup.text(clean(answer));
    String lower = cleaned.toLowerCase(Locale.ROOT);
    Optional<String> content = contentRule(cleaned);
    if (content.isPresent()) {
      return new Reject(content.get());
    }
    if (!VI_DIACRITIC.matcher(lower).find()) {
      return new Reject("diacritic");
    }
    if (!VOICE.matcher(lower).find()) {
      return new Reject("voice");
    }
    if (cleaned.length() < limits.min() || cleaned.length() > limits.max()) {
      return new Reject("length");
    }
    return new Pass(cleaned);
  }

  /**
   * The first content rule {@code fragment} breaks (banned, advice, fear, citation, leak, contact,
   * cjk), whatever its length, voice or diacritics: lets a part of an answer be checked alone.
   */
  public static Optional<String> contentRule(String fragment) {
    String cleaned = clean(fragment);
    // matching form: old-style tone placement unified (hoá giải reads as hóa giải)
    String match = SafetyLexicon.canonicalTones(cleaned.toLowerCase(Locale.ROOT));
    if (SafetyLexicon.BANNED.stream()
        .anyMatch(t -> match.contains(SafetyLexicon.canonicalTones(t)))) {
      return Optional.of("banned");
    }
    if (any(SafetyLexicon.ADVICE, match)) {
      return Optional.of("advice");
    }
    if (any(SafetyLexicon.FEAR, match)) {
      return Optional.of("fear");
    }
    if (any(SafetyLexicon.CITATION, match)) {
      return Optional.of("citation");
    }
    if (LEAK_LITERALS.stream().anyMatch(cleaned::contains) || any(LEAK_WORDS, match)) {
      return Optional.of("leak");
    }
    if (any(CONTACT, cleaned)) {
      return Optional.of("contact");
    }
    if (cleaned.codePoints().anyMatch(SafetyLexicon::isCjk)) {
      return Optional.of("cjk");
    }
    return Optional.empty();
  }

  private static String clean(String answer) {
    if (answer == null) {
      return "";
    }
    String s = SafetyLexicon.stripInvisible(Normalizer.normalize(answer, Normalizer.Form.NFC));
    s = HEADING.matcher(s).replaceAll("");
    s = EMPHASIS.matcher(s).replaceAll("");
    s = CITATION_MARK.matcher(s).replaceAll("");
    s = SPACES.matcher(s).replaceAll(" ");
    s = LINE_END_SPACES.matcher(s).replaceAll("");
    return s.strip();
  }

  private static boolean any(List<Pattern> patterns, String text) {
    for (Pattern p : patterns) {
      if (p.matcher(text).find()) {
        return true;
      }
    }
    return false;
  }
}
