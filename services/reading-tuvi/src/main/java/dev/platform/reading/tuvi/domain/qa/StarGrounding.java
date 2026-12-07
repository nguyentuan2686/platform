package dev.platform.reading.tuvi.domain.qa;

import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule {@code grounding}: every "<star> Hóa <Lộc|Quyền|Khoa|Kỵ>" an answer states must be one the
 * prompt gives, as a year's Tứ Hóa ({@code Thiên Đồng Hóa Lộc}), a natal mutagen in the chart facts
 * ({@code Thiên Lương (Hãm, Hóa Khoa)}) or a phrase of a passage. Eval 2026-12-08: the model wrote
 * garbled or misattributed pairs ("Văn Xower Hóa Khoa", "Cự Mền Hóa Lộc"), which read as chart
 * facts; such an answer is regenerated once, then answered from the knowledge base.
 */
public final class StarGrounding {

  /** Two or three capitalised words, then the mutagen: {@code Thiên Đồng Hóa Lộc}. */
  private static final Pattern STATED =
      Pattern.compile(
          "(?<![\\p{L}])(\\p{Lu}\\p{Ll}+(?: \\p{Lu}\\p{Ll}+){1,2}) [Hh]óa (Lộc|Quyền|Khoa|Kỵ)"
              + "(?![\\p{L}])");

  /** A natal mutagen in the facts: {@code Thiên Lương (Hãm, Hóa Khoa)}. */
  private static final Pattern NATAL =
      Pattern.compile(
          "(\\p{Lu}\\p{Ll}+(?: \\p{Lu}\\p{Ll}+){1,2}) \\((?:[^()]*, )?Hóa (Lộc|Quyền|Khoa|Kỵ)\\)");

  /** Sentence openers that are not part of a star name ("Vì Thái Dương Hóa Kỵ"). */
  private static final Set<String> OPENERS =
      Set.of("Vì", "Dù", "Với", "Khi", "Do", "Nhờ", "Có", "Riêng", "Còn", "Nhưng", "Và", "Năm");

  private StarGrounding() {}

  /** The first stated pair the prompt text never gives, if any. */
  public static Optional<String> ungrounded(String answer, String promptText) {
    Set<String> known = new HashSet<>();
    Matcher n = NATAL.matcher(promptText);
    while (n.find()) {
      known.add(key(n.group(1), n.group(2)));
    }
    Matcher s = STATED.matcher(promptText);
    while (s.find()) {
      for (String star : candidates(s.group(1))) {
        known.add(key(star, s.group(2)));
      }
    }
    Matcher a = STATED.matcher(answer);
    while (a.find()) {
      boolean ok = false;
      for (String star : candidates(a.group(1))) {
        if (known.contains(key(star, a.group(2)))) {
          ok = true;
          break;
        }
      }
      if (!ok) {
        return Optional.of(a.group());
      }
    }
    return Optional.empty();
  }

  /** The name as matched, and without a leading sentence opener. */
  private static Set<String> candidates(String name) {
    Set<String> out = new HashSet<>();
    out.add(name);
    int space = name.indexOf(' ');
    if (space > 0 && OPENERS.contains(name.substring(0, space))) {
      out.add(name.substring(space + 1));
    }
    // a three-word match may be "<opener-like word> <star>" or "<star> <star word>": keep the last
    // two words too
    String[] words = name.split(" ");
    if (words.length == 3) {
      out.add(words[1] + " " + words[2]);
    }
    return out;
  }

  private static String key(String star, String mutagen) {
    return star.toLowerCase(Locale.ROOT) + "|" + mutagen;
  }
}
