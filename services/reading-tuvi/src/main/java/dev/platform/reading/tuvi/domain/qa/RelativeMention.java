package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether a question names one of the asker's relatives ("mẹ con năm nay thế nào", "chồng tôi có
 * ngoại tình không") and which one, as the wire code shared with identity-svc. A relation counts
 * only when an owner follows it ("tôi", "em", "mình", "con", "anh", "chị", "cháu", optionally after
 * "của"): "bao giờ con lấy chồng", "vợ tương lai của em" and "có con trai không" are about the
 * asker. Accented phrases match {@link QuestionNormalizer#intentForm}, folded ones the words typed
 * without diacritics (same split as {@link QuestionIntent}). The earliest mention wins.
 */
public final class RelativeMention {

  private record Relation(String code, Pattern accented, Pattern folded) {}

  private static final String OWNER = " (?:của )?(?:tôi|em|mình|con|anh|chị|cháu)";
  private static final String OWNER_FOLDED = " (?:cua )?(?:toi|em|minh|con|anh|chi|chau)";

  private static final List<Relation> RELATIONS =
      List.of(
          rel("con_trai", "con trai", "con trai"),
          rel("con_gai", "con gái", "con gai"),
          rel("vo", "vợ|bà xã", "vo|ba xa"),
          rel("chong", "chồng|ông xã", "chong|ong xa"),
          rel("bo", "bố|ba|cha", "bo|ba|cha"),
          rel("me", "mẹ|má|u", "me|u"),
          rel("anh", "anh trai", "anh trai"),
          rel("chi", "chị gái", "chi gai"),
          rel("em_trai", "em trai", "em trai"),
          rel("em_gai", "em gái", "em gai"),
          rel("chau", "cháu trai|cháu gái|cháu", "chau trai|chau gai|chau"));

  private RelativeMention() {}

  private static Relation rel(String code, String accented, String folded) {
    return new Relation(
        code, word("(?:" + accented + ")" + OWNER), word("(?:" + folded + ")" + OWNER_FOLDED));
  }

  /** The relation code of the earliest relative named; {@code sanitized} in any form. */
  public static Optional<String> find(String sanitized) {
    String match = QuestionNormalizer.intentForm(sanitized == null ? "" : sanitized);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    String best = null;
    int bestAt = Integer.MAX_VALUE;
    for (Relation r : RELATIONS) {
      int at = Math.min(start(r.accented(), match), start(r.folded(), unaccented));
      if (at < bestAt) {
        bestAt = at;
        best = r.code();
      }
    }
    return Optional.ofNullable(best);
  }

  private static int start(Pattern p, String text) {
    Matcher m = p.matcher(text);
    return m.find() ? m.start() : Integer.MAX_VALUE;
  }
}
