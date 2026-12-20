package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether a question names one of the asker's relatives ("mẹ con năm nay thế nào", "chồng tôi có
 * ngoại tình không") and which one, as the wire code shared with identity-svc. A relation counts
 * only when an owner follows it ("tôi", "em", "mình", "con", "anh", "chị", "cháu", optionally after
 * "của"). Not counted, because they are about the asker or a third person:
 *
 * <ul>
 *   <li>"lấy/có/cưới/tìm/kiếm/được vợ|chồng", "vợ|chồng … tương lai|sau này", "vợ con", "chồng
 *       con", "mẹ con mình", "bố con mình" (the asker's own marriage, or the asker with family);
 *   <li>a third-person owner: "vợ anh ấy", "mẹ chị ta", "con trai anh kia";
 *   <li>two relations in one phrase ("bố mẹ tôi", "anh chị tôi", "vợ con tôi"): the caller asks
 *       which relative is meant, so no guess is made here.
 * </ul>
 *
 * Accented phrases match {@link QuestionNormalizer#intentForm}, folded ones the words typed without
 * diacritics (same split as {@link QuestionIntent}). The earliest mention wins.
 */
public final class RelativeMention {

  private record Relation(String code, Pattern accented, Pattern folded) {}

  /** Not a relative of the asker's: the asker's own marriage plans, or a third person's. */
  private static final String AFTER = "(?! (?:ấy|ta|kia|đó)(?!\\p{L}))";

  private static final String AFTER_FOLDED = "(?! (?:ay|ta|kia)(?!\\p{L}))";

  /** Only a spouse: "chồng em sau này" is the asker's own future, "bố em sau này" is not. */
  private static final String FUTURE = "(?! (?:tương lai|sau này)(?!\\p{L}))";

  private static final String FUTURE_FOLDED = "(?! (?:tuong lai|sau nay)(?!\\p{L}))";

  private static final String OWNER =
      " (?:của )?(?:tôi|em|mình|anh|chị|cháu|con(?! (?:mình|trai|gái)(?!\\p{L})))" + AFTER;

  private static final String OWNER_FOLDED =
      " (?:cua )?(?:toi|em|minh|anh|chi|chau|con(?! (?:minh|trai|gai)(?!\\p{L})))" + AFTER_FOLDED;

  /** A spouse is not "vợ con"/"chồng con", and "lấy chồng" is the asker's own. */
  private static final String OWNER_NO_CON =
      " (?:của )?(?:tôi|em|mình|anh|chị|cháu)" + AFTER + FUTURE;

  private static final String OWNER_NO_CON_FOLDED =
      " (?:cua )?(?:toi|em|minh|anh|chi|chau)" + AFTER_FOLDED + FUTURE_FOLDED;

  private static final String NOT_MARRYING = "(?<!(?:lấy|có|cưới|tìm|kiếm|được) )";
  private static final String NOT_MARRYING_FOLDED = "(?<!(?:lay|co|cuoi|tim|kiem|duoc) )";

  private static final List<Relation> RELATIONS =
      List.of(
          rel("con_trai", "con trai" + OWNER, "con trai" + OWNER_FOLDED),
          rel("con_gai", "con gái" + OWNER, "con gai" + OWNER_FOLDED),
          rel(
              "vo",
              NOT_MARRYING + "(?:vợ|bà xã)" + OWNER_NO_CON,
              NOT_MARRYING_FOLDED + "(?:vo|ba xa)" + OWNER_NO_CON_FOLDED),
          rel(
              "chong",
              NOT_MARRYING + "(?:chồng|ông xã)" + OWNER_NO_CON,
              NOT_MARRYING_FOLDED + "(?:chong|ong xa)" + OWNER_NO_CON_FOLDED),
          rel("bo", "(?:bố|ba|cha)" + OWNER, "(?:bo|ba|cha)" + OWNER_FOLDED),
          rel("me", "(?:mẹ|má|u)" + OWNER, "(?:me|u)" + OWNER_FOLDED),
          rel(
              "anh",
              "anh trai" + OWNER + "|anh tôi" + AFTER,
              "anh trai" + OWNER_FOLDED + "|anh toi" + AFTER_FOLDED),
          rel(
              "chi",
              "chị gái" + OWNER + "|chị tôi" + AFTER,
              "chi gai" + OWNER_FOLDED + "|chi toi" + AFTER_FOLDED),
          rel("em_trai", "em trai" + OWNER, "em trai" + OWNER_FOLDED),
          rel("em_gai", "em gái" + OWNER, "em gai" + OWNER_FOLDED),
          rel(
              "chau",
              "(?:cháu trai|cháu gái|cháu)" + OWNER,
              "(?:chau trai|chau gai|chau)" + OWNER_FOLDED));

  private static final String ANY = "(?:bố|ba|cha|mẹ|má|vợ|chồng|anh|chị|em|con|cháu|ông|bà)";
  private static final String ANY_FOLDED = "(?:bo|ba|cha|me|ma|vo|chong|anh|chi|em|con|chau|ong)";

  /** "bố mẹ tôi", "anh chị tôi", "vợ con tôi": two relations share one owner. */
  private static final Pattern TWO =
      word(ANY + " " + ANY + "(?: " + ANY + ")? (?:tôi|em|mình|anh|chị|cháu|con)");

  private static final Pattern TWO_FOLDED =
      word(
          ANY_FOLDED
              + " "
              + ANY_FOLDED
              + "(?: "
              + ANY_FOLDED
              + ")? (?:toi|em|minh|anh|chi|chau|con)");

  private RelativeMention() {}

  private static Relation rel(String code, String accented, String folded) {
    return new Relation(code, word("(?:" + accented + ")"), word("(?:" + folded + ")"));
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
    int two = Math.min(start(TWO, match), start(TWO_FOLDED, unaccented));
    if (two <= bestAt) {
      return Optional.empty();
    }
    return Optional.ofNullable(best);
  }

  private record Group(Set<String> codes, Pattern accented, Pattern folded) {}

  /** The owner of a group: never "em" after "anh chị" ("anh chị em trong nhà" is no owner). */
  private static final String GROUP_OWNER = " (?:của )?(?:tôi|mình|con|anh|chị|cháu|em)" + AFTER;

  private static final String GROUP_OWNER_FOLDED =
      " (?:cua )?(?:toi|minh|con|anh|chi|chau|em)" + AFTER_FOLDED;

  private static final Set<String> PARENTS = Set.of("bo", "me");
  private static final Set<String> SIBLINGS = Set.of("anh", "chi", "em_trai", "em_gai");
  private static final Set<String> CHILDREN = Set.of("con_trai", "con_gai");

  /**
   * Family groups named with one owner ("bố mẹ tôi", "anh chị tôi", "vợ con tôi"): the caller picks
   * which relative is meant. Not the asker with family ("vợ chồng em", "mẹ con mình").
   */
  private static final List<Group> GROUPS =
      List.of(
          group(
              PARENTS,
              "(?:bố mẹ|cha mẹ|ba mẹ|ba má|bố má)" + GROUP_OWNER,
              "(?:bo me|cha me|ba me|ba ma|bo ma)" + GROUP_OWNER_FOLDED),
          group(
              SIBLINGS,
              "anh chị em" + OWNER + "|anh chị (?:của )?(?:tôi|mình|con)" + AFTER,
              "anh chi em" + OWNER_FOLDED + "|anh chi (?:cua )?(?:toi|minh|con)" + AFTER_FOLDED),
          group(
              Set.of("vo", "con_trai", "con_gai"),
              "vợ con" + OWNER_NO_CON,
              "vo con" + OWNER_NO_CON_FOLDED),
          group(
              Set.of("chong", "con_trai", "con_gai"),
              "chồng con" + OWNER_NO_CON,
              "chong con" + OWNER_NO_CON_FOLDED),
          group(
              CHILDREN,
              "(?:con cái|các con)" + GROUP_OWNER,
              "(?:con cai|cac con)" + GROUP_OWNER_FOLDED));

  private static Group group(Set<String> codes, String accented, String folded) {
    return new Group(codes, word("(?:" + accented + ")"), word("(?:" + folded + ")"));
  }

  /**
   * The relation codes of the earliest family group named ("bố mẹ tôi": {@code bo}, {@code me}),
   * when it comes before any single relative; empty otherwise. {@code sanitized} in any form.
   */
  public static Optional<Set<String>> group(String sanitized) {
    String match = QuestionNormalizer.intentForm(sanitized == null ? "" : sanitized);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    Set<String> best = null;
    int bestAt = Integer.MAX_VALUE;
    for (Group g : GROUPS) {
      int at = Math.min(start(g.accented(), match), start(g.folded(), unaccented));
      if (at < bestAt) {
        bestAt = at;
        best = g.codes();
      }
    }
    if (best == null) {
      return Optional.empty();
    }
    for (Relation r : RELATIONS) {
      if (Math.min(start(r.accented(), match), start(r.folded(), unaccented)) < bestAt) {
        return Optional.empty();
      }
    }
    return Optional.of(best);
  }

  /**
   * {@code sanitized} in matching form with every mention of the relation {@code code} ("con trai
   * tôi", "con trai toi") replaced by "nó", so a check for another person ({@link
   * OtherPersonChart}) no longer sees the relative the question is read for. Unchanged (in matching
   * form) for a code with no pattern ({@code khac}).
   */
  public static String withoutRelation(String sanitized, String code) {
    String text = QuestionNormalizer.intentForm(sanitized == null ? "" : sanitized);
    for (Relation r : RELATIONS) {
      if (r.code().equals(code)) {
        text = r.accented().matcher(text).replaceAll("nó");
        text = r.folded().matcher(text).replaceAll("nó");
      }
    }
    return text;
  }

  private static int start(Pattern p, String text) {
    Matcher m = p.matcher(text);
    return m.find() ? m.start() : Integer.MAX_VALUE;
  }
}
