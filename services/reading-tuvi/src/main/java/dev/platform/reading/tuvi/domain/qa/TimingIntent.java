package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.tuvi.domain.SafetyLexicon.word;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a question asks about time: {@code timing} for "when" questions ({@code khi nào}, {@code bao
 * giờ}, {@code năm nào} ...) and {@code targetYears}, the years it names, in calendar order, at
 * most {@value #MAX_TARGET_YEARS}: explicit years within the next {@value #MAX_YEARS_AHEAD} years
 * (also a range {@code 2027-2029} or {@code từ 2027 đến 2029}), {@code năm nay}, {@code năm
 * sau}/{@code năm tới}/{@code sang năm}, and a count {@code 2 năm tới} / {@code ba năm sắp tới}
 * (this year and the next ones). Accented phrases match the {@link QuestionNormalizer#matchForm};
 * folded phrases only the words typed without diacritics, so {@code năm tôi} never reads as {@code
 * nam toi}.
 */
public record TimingIntent(boolean timing, List<Integer> targetYears) {

  static final int MAX_YEARS_AHEAD = 15;

  /** The answer has one paragraph per asked year: more would only be filler. */
  public static final int MAX_TARGET_YEARS = 3;

  public static final TimingIntent NONE = new TimingIntent(false, List.of());

  private static final List<Pattern> TIMING_ACCENTED =
      compile(
          "khi nào",
          "bao giờ",
          "lúc nào",
          "năm nào",
          "năm mấy",
          "tháng nào",
          "tháng mấy",
          "bao lâu nữa",
          "mấy tuổi",
          "tuổi nào",
          "thời điểm",
          "sắp tới");
  private static final List<Pattern> TIMING_FOLDED =
      compile(
          "khi nao",
          "bao gio",
          "luc nao",
          "nam nao",
          "nam may",
          "thang nao",
          "thang may",
          "bao lau nua",
          "may tuoi",
          "tuoi nao",
          "thoi diem",
          "sap toi");
  private static final List<Pattern> NEXT_ACCENTED = compile("năm sau", "năm tới", "sang năm");
  private static final List<Pattern> NEXT_FOLDED = compile("nam sau", "nam toi", "sang nam");
  private static final List<Pattern> THIS_ACCENTED = compile("năm nay");
  private static final List<Pattern> THIS_FOLDED = compile("nam nay");
  private static final Pattern YEAR = Pattern.compile("(?<!\\d)(\\d{4})(?!\\d)");
  private static final Pattern YEAR_RANGE =
      Pattern.compile(
          "(?<!\\d)(\\d{4})\\s*(?:-|–|đến|tới|den|toi)\\s*(?:năm\\s+|nam\\s+)?(\\d{4})(?!\\d)");

  /** {@code 2 năm tới}, {@code ba năm sắp tới}, {@code 3 nam nua}: a count of years from now. */
  private static final Pattern COUNT =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])(\\d{1,2}|hai|ba|bốn|năm|bon|nam)\\s+(?:năm|nam)\\s+"
              + "(?:tới|sắp tới|tiếp theo|nữa|toi|sap toi|tiep theo|nua)(?![\\p{L}\\p{N}])");

  private static final Map<String, Integer> COUNT_WORDS =
      Map.of("hai", 2, "ba", 3, "bốn", 4, "bon", 4, "năm", 5, "nam", 5);

  public TimingIntent {
    targetYears = targetYears == null ? List.of() : List.copyOf(targetYears);
  }

  /** {@code question} in any form (it is normalized here); {@code currentYear} in Vietnam. */
  public static TimingIntent detect(String question, int currentYear) {
    String match = QuestionNormalizer.intentForm(question == null ? "" : question);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    // a "when" by nature (cưới asks when) counts as timing too
    boolean timing =
        any(TIMING_ACCENTED, match)
            || any(TIMING_FOLDED, unaccented)
            || QuestionIntent.detect(question).timing();
    TreeSet<Integer> years = new TreeSet<>();
    String rest = match;
    // a count first, and taken out, so "2 năm tới" never also reads as "năm tới"
    Matcher count = COUNT.matcher(rest);
    if (count.find()) {
      int n = count(count.group(1));
      for (int i = 0; i < Math.min(n, MAX_TARGET_YEARS); i++) {
        years.add(currentYear + i);
      }
      rest = count.replaceAll(" ");
    }
    Matcher range = YEAR_RANGE.matcher(rest);
    while (range.find()) {
      int from = Integer.parseInt(range.group(1));
      int to = Integer.parseInt(range.group(2));
      for (int y = from; y <= to && y <= from + MAX_TARGET_YEARS; y++) {
        addIfInRange(years, y, currentYear);
      }
    }
    rest = range.replaceAll(" ");
    Matcher m = YEAR.matcher(rest);
    while (m.find()) {
      addIfInRange(years, Integer.parseInt(m.group(1)), currentYear);
    }
    String restUnaccented = QuestionNormalizer.unaccentedWords(rest);
    if (any(THIS_ACCENTED, rest) || any(THIS_FOLDED, restUnaccented)) {
      years.add(currentYear);
    }
    if (any(NEXT_ACCENTED, rest) || any(NEXT_FOLDED, restUnaccented)) {
      years.add(currentYear + 1);
    }
    return new TimingIntent(timing, years.stream().limit(MAX_TARGET_YEARS).toList());
  }

  /** Whether the question names any year. */
  public boolean asksYears() {
    return !targetYears.isEmpty();
  }

  private static int count(String token) {
    Integer word = COUNT_WORDS.get(token);
    return word != null ? word : Integer.parseInt(token);
  }

  private static void addIfInRange(TreeSet<Integer> years, int y, int currentYear) {
    if (y >= currentYear && y <= currentYear + MAX_YEARS_AHEAD) {
      years.add(y);
    }
  }

  private static List<Pattern> compile(String... phrases) {
    return List.of(phrases).stream().map(p -> word(p)).toList();
  }

  private static boolean any(List<Pattern> patterns, String text) {
    return patterns.stream().anyMatch(p -> p.matcher(text).find());
  }
}
