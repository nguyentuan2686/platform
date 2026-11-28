package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.SafetyLexicon;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One text pipeline for questions. {@link #clean} gives the text that is sent to the model; {@link
 * #normalize} (cache key) and {@link #matchForm} (keyword matching) are derived from it, so the
 * guard always sees what the model will see.
 */
public final class QuestionNormalizer {

  private static final Pattern CRLF = Pattern.compile("\\r\\n?");
  private static final Pattern SPACE_LIKE = Pattern.compile("[\\p{Z}\\t\\f\\x0B]");

  /**
   * Every angle bracket and backtick, not only {@code <<<}/{@code >>>} runs: removing whole runs
   * once can rebuild them ({@code ">><<<>"} becomes {@code ">>>"}); removing every single character
   * cannot. A tử vi question has no use for them.
   */
  private static final Pattern DELIMITERS = Pattern.compile("[<>`]");

  private static final Pattern SPACES = Pattern.compile(" {2,}");
  private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");
  private static final Pattern TRAILING = Pattern.compile("[\\s?.!…]+$");
  private static final Pattern IN_WORD_PUNCT = Pattern.compile("(?<=\\p{L})[-_.·/]+(?=\\p{L})");
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Pattern VI_DIACRITIC =
      Pattern.compile("[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]");
  private static final String BLANK = "·";

  private QuestionNormalizer() {}

  /**
   * The text sent to the model: NFKC (folds full-width forms), Cyrillic/Greek look-alikes mapped to
   * Latin, invisible characters dropped, every Unicode space or tab turned into one space, newlines
   * kept, and every {@code <}, {@code >} and backtick removed ({@link #stripDelimiters}).
   */
  public static String clean(String text) {
    if (text == null) {
      return "";
    }
    String s = Normalizer.normalize(text, Normalizer.Form.NFKC);
    s = SafetyLexicon.mapLookAlikes(s);
    s = CRLF.matcher(s).replaceAll("\n");
    s = SPACE_LIKE.matcher(s).replaceAll(" ");
    s = SafetyLexicon.stripInvisible(s);
    s = stripDelimiters(s);
    s = SPACES.matcher(s).replaceAll(" ");
    return s.strip();
  }

  /**
   * {@code text} without any {@code <}, {@code >} or backtick, so it can neither contain nor
   * rebuild the prompt delimiters {@code <<<} and {@code >>>}; idempotent.
   */
  public static String stripDelimiters(String text) {
    return DELIMITERS.matcher(text).replaceAll("");
  }

  /**
   * Cache key: {@link #clean}, whitespace collapsed, lowercase (ROOT), trailing {@code ?.!…} cut.
   */
  public static String normalize(String text) {
    String s = WHITESPACE.matcher(clean(text)).replaceAll(" ").toLowerCase(Locale.ROOT);
    return TRAILING.matcher(s).replaceAll("");
  }

  /**
   * Keyword-matching form: {@link #normalize}, old-style tone placement unified ({@code hoá} reads
   * as {@code hóa}), and hyphens, underscores, dots or slashes between letters read as spaces.
   */
  public static String matchForm(String text) {
    String s = SafetyLexicon.canonicalTones(normalize(text));
    return IN_WORD_PUNCT.matcher(s).replaceAll(" ");
  }

  /**
   * {@code match} (a {@link #matchForm}) with every word that carries a Vietnamese diacritic
   * replaced by a placeholder, so folded phrases match only what was typed without diacritics.
   */
  public static String unaccentedWords(String match) {
    StringBuilder sb = new StringBuilder(match.length());
    for (String w : match.split(" ")) {
      if (!sb.isEmpty()) {
        sb.append(' ');
      }
      sb.append(VI_DIACRITIC.matcher(w).find() ? BLANK : w);
    }
    return sb.toString();
  }

  /**
   * Intent-matching form: {@link #matchForm} with common teen-code and chat abbreviations written
   * out ({@code ck} reads as {@code chồng}, {@code bh} as {@code bao giờ}, {@code ko} as {@code
   * không}). For intent and timing detection only, never for the guard.
   */
  public static String intentForm(String text) {
    Matcher m = WORD.matcher(matchForm(text));
    StringBuilder out = new StringBuilder();
    while (m.find()) {
      m.appendReplacement(out, Matcher.quoteReplacement(TEEN.getOrDefault(m.group(), m.group())));
    }
    m.appendTail(out);
    return out.toString();
  }

  private static final Pattern WORD =
      Pattern.compile("(?<![\\p{L}\\p{N}])\\p{L}+(?![\\p{L}\\p{N}])");

  private static final Map<String, String> TEEN =
      Map.ofEntries(
          Map.entry("ck", "chồng"),
          Map.entry("chg", "chồng"),
          Map.entry("vk", "vợ"),
          Map.entry("ny", "người yêu"),
          Map.entry("nyc", "người yêu cũ"),
          Map.entry("iu", "yêu"),
          Map.entry("cv", "công việc"),
          Map.entry("cty", "công ty"),
          Map.entry("bh", "bao giờ"),
          Map.entry("bjo", "bao giờ"),
          Map.entry("bgio", "bao giờ"),
          Map.entry("bjh", "bao giờ"),
          Map.entry("h", "giờ"),
          Map.entry("ko", "không"),
          Map.entry("k", "không"),
          Map.entry("kh", "không"),
          Map.entry("hok", "không"),
          Map.entry("khum", "không"),
          Map.entry("hem", "không"),
          Map.entry("j", "gì"),
          Map.entry("dc", "được"),
          Map.entry("đc", "được"),
          Map.entry("đk", "được"),
          Map.entry("ntn", "như thế nào"),
          Map.entry("mn", "mọi người"),
          Map.entry("ng", "người"),
          Map.entry("ngta", "người ta"),
          Map.entry("vs", "với"),
          Map.entry("mk", "mình"),
          Map.entry("mik", "mình"),
          Map.entry("gđ", "gia đình"),
          Map.entry("gd", "gia đình"),
          Map.entry("trc", "trước"),
          Map.entry("nhiu", "nhiêu"),
          Map.entry("xkld", "xuất khẩu lao động"),
          Map.entry("bđs", "bất động sản"),
          Map.entry("bds", "bất động sản"));

  /** Lowercase text with Vietnamese diacritics removed ({@code đ} becomes {@code d}). */
  public static String fold(String text) {
    String s = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
    return MARKS.matcher(s).replaceAll("").replace('đ', 'd');
  }
}
