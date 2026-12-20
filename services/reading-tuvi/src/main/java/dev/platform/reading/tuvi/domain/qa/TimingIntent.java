package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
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
 * nam toi}. {@code longRange}: the question asks about the long run ({@code về sau}, {@code lâu
 * dài}, {@code về già}, {@code cả đời} ...); a follow-up asking it reads the whole-life line and
 * the đại hạn even when it inherits an earlier question's years (prod 2026-12-13).
 */
public record TimingIntent(boolean timing, List<Integer> targetYears, boolean longRange) {

  static final int MAX_YEARS_AHEAD = 15;

  /** The answer has one paragraph per asked year: more would only be filler. */
  public static final int MAX_TARGET_YEARS = 3;

  public static final TimingIntent NONE = new TimingIntent(false, List.of());

  /** "Về sau", "lâu dài", "về già", "cả đời": the long run, not a year. */
  private static final List<Pattern> LONG_ACCENTED =
      compile(
          "về sau",
          "sau này",
          "lâu dài",
          "dài lâu",
          "dài hạn",
          "về già",
          "tuổi già",
          "cuối đời",
          "cả đời",
          "trọn đời",
          "suốt đời",
          "tương lai xa",
          "mai sau");

  private static final List<Pattern> LONG_FOLDED =
      compile(
          "ve sau",
          "lau dai",
          "ve gia",
          "tuoi gia",
          "cuoi doi",
          "ca doi",
          "tron doi",
          "suot doi",
          "tuong lai xa",
          "mai sau");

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

  /** {@code năm sau nữa}, {@code năm tới nữa} (accented or not): two years from now. */
  private static final Pattern AFTER_NEXT =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])(?:năm|nam)\\s+(?:sau|tới|toi)\\s+(?:nữa|nua)(?![\\p{L}\\p{N}])");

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

  /** A two-digit year counts only this close to the current year ({@code năm 50} is not 2050). */
  static final int SHORT_YEAR_WINDOW = 10;

  private static final String NOT_AGE = "(?!\\s*(?:tuổi|tuoi))";
  private static final Pattern AFTER_NAM =
      Pattern.compile("(?<![\\p{L}\\p{N}])(năm|nam)\\s+(\\d{2})(?!\\d)" + NOT_AGE);
  private static final Pattern APOSTROPHE = Pattern.compile("['’‘](\\d{2})(?!\\d)" + NOT_AGE);
  private static final String JOIN =
      "(\\s*(?:,|-|–|với|và|hay|hoặc|đến|tới|voi|va|hoac|den)\\s*(?:(?:năm|nam)\\s+)?)";
  private static final Pattern LIST_NEXT =
      Pattern.compile("(?<!\\d)(\\d{4})" + JOIN + "(\\d{2})(?!\\d)" + NOT_AGE);
  private static final Pattern SPACE_NEXT =
      Pattern.compile("(?<!\\d)(\\d{4})(\\s+)(\\d{2})(?!\\d)" + NOT_AGE);
  private static final Pattern BARE_PAIR =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}'’‘])(\\d{2})(\\s*(?:-|–|với|và|hay|voi|va)\\s*)(\\d{2})(?!\\d)"
              + NOT_AGE);

  private static final Map<String, Integer> COUNT_WORDS =
      Map.of("hai", 2, "ba", 3, "bốn", 4, "bon", 4, "năm", 5, "nam", 5);

  public TimingIntent {
    targetYears = targetYears == null ? List.of() : List.copyOf(targetYears);
  }

  /** Not about the long run. */
  public TimingIntent(boolean timing, List<Integer> targetYears) {
    this(timing, targetYears, false);
  }

  /** The same intent as a "when" question: it gets the đại hạn lines. */
  public TimingIntent withTiming() {
    return new TimingIntent(true, targetYears, longRange);
  }

  /**
   * "The coming years" with no count: the next {@value #MAX_TARGET_YEARS} years from this one (prod
   * test 2026-12-11: "bao năm sau tôi có hạn" was read as next year only).
   */
  private static final Pattern COMING_YEARS =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])(?:bao năm sau|bao năm tới|mấy năm tới|mấy năm sau|những năm tới"
              + "|những năm sau|vài năm tới|vài năm sau|các năm tới|bao nam sau|bao nam toi"
              + "|may nam toi|may nam sau|nhung nam toi|nhung nam sau|vai nam toi|vai nam sau"
              + "|cac nam toi)(?![\\p{L}\\p{N}])");

  /**
   * A bare two-digit number that is no age, amount or date part: in a follow-up after a question
   * about a year it is a year ("còn 27" after "sức khỏe năm nay", prod test 2026-12-11).
   */
  private static final Pattern BARE_TWO_DIGITS =
      Pattern.compile(
          "(?<![\\d.,/:\\p{L}])(?<!(?:ngày|ngay|hôm|hom|mùng|mung|tháng|thang|số|so|phòng|phong|tuổi|tuoi)\\s)(\\d{2})(?![\\d.,/:%]|\\s*(?:tuổi|tuoi|triệu|trieu|tr|k|tỷ|ty"
              + "|củ|cu|tháng|thang|ngày|ngay|giờ|gio|phút|phut|lần|lan|người|nguoi|kg|cm))");

  /**
   * As {@link #detect(String, int)}, with bare two-digit numbers read as years when they lie within
   * the window of {@code currentYear}. Only for a follow-up whose thread already asked a year: on
   * its own "27" is as likely an age.
   */
  public static TimingIntent detectFollowUp(String question, int currentYear) {
    String q = question == null ? "" : question;
    String expanded =
        replace(
            BARE_TWO_DIGITS,
            QuestionNormalizer.intentForm(q),
            m -> {
              String y = full(m.group(1), currentYear);
              return y.length() == 4 ? "năm " + y : m.group();
            });
    return detect(expanded, currentYear);
  }

  /**
   * A day and month without a year: "ngày 26.1" (after ngày, hôm or mùng), "26/1" (a slash is never
   * money), "26 tháng 1". Never "vay 1.5 tỷ" (a dot without ngày) or "26.1.2027" (a full date, read
   * by {@link #YEAR}).
   */
  private static final List<Pattern> DAY_MONTH =
      List.of(
          Pattern.compile(
              "(?<![\\p{L}\\p{N}])(?:ngày|ngay|hôm|hom|mùng|mung)\\s+(\\d{1,2})[./-](\\d{1,2})(?![\\d]|[./-]\\d)"),
          Pattern.compile("(?<![\\d.,/])(\\d{1,2})/(\\d{1,2})(?![\\d]|/\\d)"),
          Pattern.compile("(?<![\\d.,/])(\\d{1,2})\\s+(?:tháng|thang)\\s+(\\d{1,2})(?!\\d)"));

  /** {@code question} in any form (it is normalized here); {@code currentYear} in Vietnam. */
  public static TimingIntent detect(String question, int currentYear) {
    return detect(question, currentYear, null);
  }

  /**
   * As {@link #detect(String, int)}, and a day and month without a year reads as their next
   * occurrence from {@code today} (Vietnam): asked on 2026-12-11, "cưới ngày 26.1" asks about 2027.
   * The chart reads years, so the answer speaks to that year (prod test 2026-12-11).
   */
  public static TimingIntent detect(String question, java.time.LocalDate today) {
    return detect(question, today.getYear(), today);
  }

  private static TimingIntent detect(String question, int currentYear, java.time.LocalDate today) {
    String match = QuestionNormalizer.intentForm(question == null ? "" : question);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    // a "when" by nature (cưới asks when) counts as timing too
    boolean timing =
        any(TIMING_ACCENTED, match)
            || any(TIMING_FOLDED, unaccented)
            || QuestionIntent.detect(question).timing();
    TreeSet<Integer> years = new TreeSet<>();
    String rest = expandShortYears(match, currentYear);
    // "the coming years" first, and taken out, so "mấy năm tới" never also reads as "năm tới"
    Matcher coming = COMING_YEARS.matcher(rest);
    if (coming.find()) {
      for (int i = 0; i < MAX_TARGET_YEARS; i++) {
        years.add(currentYear + i);
      }
      timing = true;
      rest = coming.replaceAll(" ");
    }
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
    // "năm sau nữa": the year after next, taken out so it never also reads as "năm sau"
    Matcher after = AFTER_NEXT.matcher(rest);
    if (after.find()) {
      years.add(currentYear + 2);
      rest = after.replaceAll(" ");
    }
    String restUnaccented = QuestionNormalizer.unaccentedWords(rest);
    if (any(THIS_ACCENTED, rest) || any(THIS_FOLDED, restUnaccented)) {
      years.add(currentYear);
    }
    if (any(NEXT_ACCENTED, rest) || any(NEXT_FOLDED, restUnaccented)) {
      years.add(currentYear + 1);
    }
    if (today != null) {
      for (Pattern p : DAY_MONTH) {
        Matcher d = p.matcher(rest);
        while (d.find()) {
          int day = Integer.parseInt(d.group(1));
          int month = Integer.parseInt(d.group(2));
          if (day >= 1 && day <= 31 && month >= 1 && month <= 12) {
            boolean passed =
                month < today.getMonthValue()
                    || (month == today.getMonthValue() && day < today.getDayOfMonth());
            years.add(passed ? today.getYear() + 1 : today.getYear());
            timing = true;
          }
        }
      }
    }
    boolean longRange = any(LONG_ACCENTED, match) || any(LONG_FOLDED, unaccented);
    return new TimingIntent(timing, years.stream().limit(MAX_TARGET_YEARS).toList(), longRange);
  }

  /**
   * Two-digit years written out as {@code 20YY}, only where they read as a year: after {@code
   * năm}/{@code nam} ({@code năm 26}), after an apostrophe ({@code '27}), after a year in a list or
   * range ({@code 2026-27}, {@code năm 26 với 27}, {@code năm 27, 28}), or as a pair of close years
   * ({@code 26 với 27}, {@code 26-27}). Never before {@code tuổi} (an age), and only within {@value
   * #SHORT_YEAR_WINDOW} years of {@code currentYear}.
   */
  static String expandShortYears(String text, int currentYear) {
    String s = replace(AFTER_NAM, text, m -> m.group(1) + " " + full(m.group(2), currentYear));
    s = replace(APOSTROPHE, s, m -> full(m.group(1), currentYear));
    s =
        replace(
            BARE_PAIR,
            s,
            m -> {
              String a = full(m.group(1), currentYear);
              String b = full(m.group(3), currentYear);
              boolean close =
                  a.length() == 4
                      && b.length() == 4
                      && Integer.parseInt(b) > Integer.parseInt(a)
                      && Integer.parseInt(b) - Integer.parseInt(a) <= MAX_TARGET_YEARS;
              return close ? a + m.group(2) + b : m.group();
            });
    // a list or range continues a full year: repeat for "năm 26, 27 và 28"; with no separator
    // ("năm 26 27", eval 2026-12-08) only a close later year
    for (int i = 0; i < MAX_TARGET_YEARS; i++) {
      String next =
          replace(LIST_NEXT, s, m -> m.group(1) + m.group(2) + full(m.group(3), currentYear));
      next =
          replace(
              SPACE_NEXT,
              next,
              m -> {
                String b = full(m.group(3), currentYear);
                int gap = b.length() == 4 ? Integer.parseInt(b) - Integer.parseInt(m.group(1)) : -1;
                return gap > 0 && gap <= MAX_TARGET_YEARS ? m.group(1) + m.group(2) + b : m.group();
              });
      if (next.equals(s)) {
        break;
      }
      s = next;
    }
    return s;
  }

  /**
   * {@code 20YY} when it lies within the window of {@code currentYear}, else the digits as they
   * are.
   */
  private static String full(String twoDigits, int currentYear) {
    int y = 2000 + Integer.parseInt(twoDigits);
    return Math.abs(y - currentYear) <= SHORT_YEAR_WINDOW ? Integer.toString(y) : twoDigits;
  }

  private static String replace(
      Pattern p, String text, java.util.function.Function<Matcher, String> f) {
    return p.matcher(text).replaceAll(m -> Matcher.quoteReplacement(f.apply((Matcher) m)));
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
