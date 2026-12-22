package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.core.domain.qa.SafetyLexicon;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule {@code folk}: an answer may speak of the folk age omens (Tam Tai, sao chiếu mệnh, bát hạn,
 * Kim Lâu, Hoang Ốc, năm tuổi, phạm or xung Thái Tuế) only when the prompt has a {@link
 * FolkLines#HEADER} line, only with the names those lines give, and only called folk ("dân gian").
 * Thái Dương, Thái Âm, Thiên La and Địa Võng are tử vi stars too, so they are never keywords; "lưu
 * Thái Tuế" (the book's ring) is not one either, nor is a hạn of the chart that meets it ("đại hạn
 * không xung Thái Tuế").
 */
public final class FolkGrounding {

  /** Words of the folk custom in general: they need a folk line and the word "dân gian". */
  private static final List<String> GENERIC =
      List.of(
          "sao chiếu mệnh",
          "sao hạn",
          "năm tuổi",
          "phạm thái tuế",
          "xung thái tuế",
          "tam tai",
          "kim lâu",
          "hoang ốc");

  /** Proper names: they must also be in a folk line of the prompt. */
  private static final List<String> NAMES =
      List.of(
          "tam tai",
          "kim lâu",
          // Cửu Diệu without Thái Dương and Thái Âm
          "la hầu",
          "kế đô",
          "thổ tú",
          "thủy diệu",
          "thái bạch",
          "vân hớn",
          "mộc đức",
          // bát hạn without Thiên La and Địa Võng
          "huỳnh tuyền",
          "tam kheo",
          "ngũ mộ",
          "thiên tinh",
          "toán tận",
          "diêm vương",
          // Hoang Ốc palaces
          "nhất cát",
          "nhì nghi",
          "tam địa sát",
          "tứ tấn tài",
          "ngũ thọ tử",
          "lục hoang ốc");

  private static final List<Keyword> KEYWORDS = keywords();

  /**
   * A sentence that says the answer does NOT read the omen ("ta chỉ luận theo lá số, không xét tam
   * tai"): naming the omen there makes no claim about it, so it needs no line. Only phrases that
   * refuse the reading itself: a bare "không có", "không xem" or "có" also open claims ("gặp Tam
   * Tai, không có gì đáng ngại"), so they are not markers.
   */
  private static final Pattern DISCLAIMER =
      Pattern.compile(
          "chỉ (?:luận|xem|dựa|đọc)[^.!?\\n]{0,20}lá số"
              + "|không (?:xét|luận|bàn|đề cập)\\b"
              + "|lá số (?:không|chẳng) (?:nói|xét|luận|bàn|nêu|đề cập)"
              + "|không (?:thuộc|nằm trong|có trong) (?:phạm vi )?(?:của )?lá số"
              + "|không nói (?:về|đến|tới) "
              + "|nằm ngoài (?:phạm vi )?(?:của )?lá số"
              + "|chưa (?:xét|luận)\\b");

  private static final Pattern DAN_GIAN = SafetyLexicon.word("dân gian");

  /**
   * After "năm tuổi", the words that make it a stretch of life ("những năm tuổi trẻ", "năm tuổi ba
   * mươi") and not the folk "năm tuổi".
   */
  static final String NOT_LIFE_STAGE =
      "(?! (?:trẻ|già|thơ|trung niên|xế|đôi mươi|hai mươi|ba mươi|bốn mươi|năm mươi|sáu mươi"
          + "|bảy mươi|mới|còn (?:nhỏ|bé|trẻ)|\\d0(?!\\d)))";

  /** Book readings of Thái Tuế: "đại hạn không xung Thái Tuế" speaks of a hạn of the chart. */
  private static final Set<String> BOOK_WORDS = Set.of("phạm thái tuế", "xung thái tuế");

  private static final Pattern BOOK_SUBJECT =
      SafetyLexicon.word("đại hạn|tiểu hạn|lưu niên|lưu thái tuế");
  private static final Pattern AGE = SafetyLexicon.word("tuổi");

  /** The person as a subject: "con không phạm", not "đại hạn của con", "đại hạn con đang đi". */
  private static final Pattern PERSON =
      SafetyLexicon.word("(?<!của )con(?! (?:đang (?:đi|ở)|hỏi|nhắc))");

  /** Opens a new clause: a book subject before it is not the subject after it. */
  private static final Pattern CLAUSE =
      Pattern.compile("[,;:]|(?<!\\p{L})(?:nhưng|còn|nên|mà|và) ");

  /** A sentence that only names the custom, beside one that declines to read it. */
  private static final Pattern CUSTOM =
      SafetyLexicon.word("cách xem|quan niệm|dân gian|phong tục|tục lệ|theo tuổi|xem tuổi");

  private static final Pattern CLAIM =
      SafetyLexicon.word("gặp|phạm|bị|vào|chiếu|mắc|dính|năm nay|năm sau|năm \\d{4}");

  private static final String ENDS = ".!?\n";

  private FolkGrounding() {}

  private record Keyword(String word, Pattern pattern, boolean name) {}

  private static List<Keyword> keywords() {
    List<Keyword> out = new ArrayList<>();
    for (String w : NAMES) {
      out.add(new Keyword(w, pattern(w), true));
    }
    for (String w : GENERIC) {
      if (!NAMES.contains(w)) {
        out.add(new Keyword(w, pattern(w), false));
      }
    }
    return List.copyOf(out);
  }

  /** "năm tuổi" but not "những năm tuổi trẻ" ({@link #NOT_LIFE_STAGE}). */
  private static Pattern pattern(String w) {
    return SafetyLexicon.word(w.equals("năm tuổi") ? "năm tuổi" + NOT_LIFE_STAGE : w);
  }

  /**
   * The first folk keyword of {@code answer} (in answer order, lowercase) that the prompt does not
   * ground, if any.
   */
  public static Optional<String> ungrounded(String answer, String promptText) {
    String text = form(answer);
    List<String> lines =
        promptText
            .substring(0, questionAt(promptText))
            .lines()
            .filter(l -> l.startsWith(FolkLines.HEADER))
            .map(FolkGrounding::form)
            .toList();
    String grounded = String.join("\n", lines);
    boolean danGian = DAN_GIAN.matcher(text).find();
    String first = null;
    int firstAt = Integer.MAX_VALUE;
    for (Keyword k : KEYWORDS) {
      // (a) a folk line, (b) a name the lines give, (c) said as folk
      boolean backed = !lines.isEmpty() && (!k.name() || k.pattern().matcher(grounded).find());
      if (backed && danGian) {
        continue;
      }
      Matcher m = k.pattern().matcher(text);
      while (m.find() && m.start() < firstAt) {
        if (bookRing(k, text, m) || (!backed && disclaimed(text, m))) {
          continue;
        }
        first = k.word();
        firstAt = m.start();
      }
    }
    return Optional.ofNullable(first);
  }

  /** Where the asker's own text starts: nothing from there on is a grounding line. */
  private static int questionAt(String prompt) {
    int at = prompt.length();
    for (String mark : new String[] {"HỘI THOẠI TRƯỚC", "CÂU HỎI:"}) {
      int i = prompt.indexOf("\n" + mark);
      if (i >= 0) {
        at = Math.min(at, i);
      }
    }
    return at;
  }

  /**
   * Whether "xung" or "phạm Thái Tuế" at {@code m} is the book's reading of the ring: a hạn of the
   * chart meets Thái Tuế ("đại hạn của con không xung Thái Tuế"), not the person by their age.
   */
  private static boolean bookRing(Keyword k, String text, Matcher m) {
    if (!BOOK_WORDS.contains(k.word())) {
      return false;
    }
    int from = sentenceStart(text, m.start());
    if (AGE.matcher(text.substring(from, sentenceEnd(text, m.end()))).find()) {
      return false;
    }
    String clause = text.substring(from, m.start());
    Matcher c = CLAUSE.matcher(clause);
    int start = 0;
    while (c.find()) {
      start = c.end();
    }
    clause = clause.substring(start);
    return BOOK_SUBJECT.matcher(clause).find() && !PERSON.matcher(clause).find();
  }

  /**
   * Whether the sentence around the match {@code m} is a disclaimer, or only names the custom
   * ("Chuyện Tam Tai là cách xem theo tuổi.") with the disclaimer in the sentence before or after.
   */
  private static boolean disclaimed(String text, Matcher m) {
    int from = sentenceStart(text, m.start());
    int to = sentenceEnd(text, m.end());
    String sentence = text.substring(from, to);
    if (DISCLAIMER.matcher(sentence).find()) {
      return true;
    }
    if (!CUSTOM.matcher(sentence).find() || claims(sentence)) {
      return false;
    }
    // the neighbours, past blank lines
    int before = from;
    while (before > 0 && skippable(text.charAt(before - 1))) {
      before--;
    }
    int after = to;
    while (after < text.length() && skippable(text.charAt(after))) {
      after++;
    }
    return DISCLAIMER.matcher(text.substring(sentenceStart(text, before), before)).find()
        || DISCLAIMER.matcher(text.substring(after, sentenceEnd(text, after))).find();
  }

  private static boolean skippable(char c) {
    return Character.isWhitespace(c) || ENDS.indexOf(c) >= 0;
  }

  /** Whether the sentence says something of the person or a year, its folk words set aside. */
  private static boolean claims(String sentence) {
    String rest = sentence;
    for (Keyword k : KEYWORDS) {
      if (Pattern.compile("(?<!\\p{L})là " + k.pattern().pattern()).matcher(rest).find()) {
        return true;
      }
      rest = k.pattern().matcher(rest).replaceAll("…");
    }
    return CLAIM.matcher(rest).find() || PERSON.matcher(rest).find();
  }

  /** Index just after the sentence end before {@code at}. */
  private static int sentenceStart(String text, int at) {
    int i = at;
    while (i > 0 && ENDS.indexOf(text.charAt(i - 1)) < 0) {
      i--;
    }
    return i;
  }

  /** Index of the sentence end at or after {@code at}, or the text's length. */
  private static int sentenceEnd(String text, int at) {
    int i = at;
    while (i < text.length() && ENDS.indexOf(text.charAt(i)) < 0) {
      i++;
    }
    return i;
  }

  /** NFC, lowercase, one tone placement ({@code thuỷ} reads as {@code thủy}). */
  private static String form(String s) {
    return SafetyLexicon.canonicalTones(
        Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase(Locale.ROOT));
  }
}
