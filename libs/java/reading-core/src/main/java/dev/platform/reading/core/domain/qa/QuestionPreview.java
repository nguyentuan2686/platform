package dev.platform.reading.core.domain.qa;

import java.util.regex.Pattern;

/**
 * The start of a stored question for its owner's history list: at most {@value #MAX} characters
 * (code points), cut on a word boundary and ended with {@code …} when the question is longer. Shown
 * to the owner only; never logged.
 */
public final class QuestionPreview {

  public static final int MAX = 60;

  private static final String ELLIPSIS = "…";
  private static final Pattern SPACES = Pattern.compile("\\s+");
  private static final Pattern TRAILING = Pattern.compile("[\\s\\p{Punct}…]+$");

  private QuestionPreview() {}

  /** Empty for a null or blank question. */
  public static String of(String question) {
    if (question == null) {
      return "";
    }
    String s = SPACES.matcher(question).replaceAll(" ").strip();
    if (s.codePointCount(0, s.length()) <= MAX) {
      return s;
    }
    // room for the ellipsis
    int end = s.offsetByCodePoints(0, MAX - 1);
    String head = s.substring(0, end);
    if (!Character.isWhitespace(s.codePointAt(end))) {
      int space = head.lastIndexOf(' ');
      if (space > 0) {
        head = head.substring(0, space);
      }
    }
    return TRAILING.matcher(head).replaceAll("") + ELLIPSIS;
  }
}
