package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.core.domain.qa.SafetyLexicon;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule {@code folk}: an answer may speak of the folk age omens (Tam Tai, sao chiếu mệnh, bát hạn,
 * Kim Lâu, Hoang Ốc, năm tuổi, phạm or xung Thái Tuế) only when the prompt has a {@link
 * FolkLines#HEADER} line, only with the names those lines give, and only called folk ("dân gian").
 * Thái Dương, Thái Âm, Thiên La and Địa Võng are tử vi stars too, so they are never keywords; "lưu
 * Thái Tuế" (the book's ring) is not one either.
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
              + "|chưa (?:xét|luận)\\b");

  private static final Pattern DAN_GIAN = SafetyLexicon.word("dân gian");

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

  /** "năm tuổi" but not "những năm tuổi trẻ". */
  private static Pattern pattern(String w) {
    return SafetyLexicon.word(w.equals("năm tuổi") ? "năm tuổi(?! trẻ)" : w);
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
      Matcher m = k.pattern().matcher(text);
      if (!m.find() || m.start() >= firstAt) {
        continue;
      }
      // (a) a folk line, (c) said as folk, (b) a name the lines give
      boolean ok =
          !lines.isEmpty() && danGian && (!k.name() || k.pattern().matcher(grounded).find());
      boolean backed = !lines.isEmpty() && (!k.name() || k.pattern().matcher(grounded).find());
      if (!ok && !backed && disclaimed(text, m)) {
        ok = true;
      }
      if (!ok) {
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

  /** Whether the sentence around the match {@code m} is a disclaimer. */
  private static boolean disclaimed(String text, Matcher m) {
    int from = -1;
    int to = text.length();
    for (char c : new char[] {'.', '!', '?', '\n'}) {
      from = Math.max(from, text.lastIndexOf(c, m.start()));
      int i = text.indexOf(c, m.end());
      if (i >= 0) {
        to = Math.min(to, i);
      }
    }
    return DISCLAIMER.matcher(text.substring(from + 1, to)).find();
  }

  /** NFC, lowercase, one tone placement ({@code thuỷ} reads as {@code thủy}). */
  private static String form(String s) {
    return SafetyLexicon.canonicalTones(
        Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase(Locale.ROOT));
  }
}
