package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import java.util.regex.Pattern;

/**
 * Whether a question asks for another person's chart: "lá số của vợ tôi", or that person's birth
 * data ("bạn gái tôi sinh ngày …", "người sinh năm 1995 có hợp với tôi không"). A chart is read for
 * its own owner, so such a question is refused (never charged) instead of being answered from the
 * asker's chart. The asker's own birth data ("con sinh năm 1994", "em sinh năm 1996") and family
 * questions without birth data ("bố mẹ tôi năm nay có khỏe không") are not. Matched on the question
 * as sent to the model (dates hidden as {@code [đã ẩn]}), accented phrases on {@link
 * QuestionNormalizer#intentForm}, folded ones on the words typed without diacritics. Kept in one
 * place so the relatives feature can route these questions later.
 */
public final class OtherPersonChart {

  /** Another person, named by a relation; never the bare self-references con, em, anh, mình. */
  private static final String OTHER =
      "bạn gái|bạn trai|người yêu|người ấy|vợ|chồng|ông xã|bà xã|bố|mẹ|cha|bố mẹ|cha mẹ|ba mẹ"
          + "|con trai|con gái|con tôi|con mình|con của tôi|đứa con|anh trai|chị gái|em trai"
          + "|em gái|anh tôi|chị tôi|em tôi|anh ấy|chị ấy|cô ấy|bạn tôi|bạn thân|bạn của tôi"
          + "|sếp|đồng nghiệp|người khác|người đó|người kia|ông|bà|cháu";

  private static final String OTHER_FOLDED =
      "ban gai|ban trai|nguoi yeu|nguoi ay|vo|chong|ong xa|ba xa|bo|me|bo me|cha me|ba me"
          + "|con trai|con gai|con toi|con minh|dua con|anh trai|chi gai|em trai|em gai|anh toi"
          + "|chi toi|em toi|anh ay|chi ay|co ay|ban toi|ban than|sep|dong nghiep|nguoi khac"
          + "|nguoi do|nguoi kia";

  /** A birth date or year right after "sinh": digits, or a date the scrubber hid. */
  private static final String BIRTH = "sinh(?: vào)?(?: ngày| năm| tháng)? ?(?:\\d|\\[đã ẩn\\])";

  private static final String BIRTH_FOLDED = "sinh(?: vao)?(?: ngay| nam| thang)? ?(?:\\d|·)";

  /** "lá số (của|cho) <other>". */
  private static final Pattern CHART = word("lá số (?:của |cho )?(?:" + OTHER + ")");

  private static final Pattern CHART_FOLDED = word("la so (?:cua |cho )?(?:" + OTHER_FOLDED + ")");

  /** "<other> [up to three words] sinh <date>". */
  private static final Pattern BORN = word("(?:" + OTHER + ")(?: \\S+){0,3} " + BIRTH);

  private static final Pattern BORN_FOLDED =
      word("(?:" + OTHER_FOLDED + ")(?: \\S+){0,3} " + BIRTH_FOLDED);

  /** "người sinh năm 1995 … hợp": a stranger's year against the asker's. */
  private static final Pattern STRANGER = word("người " + BIRTH + ".*(?<!\\p{L})hợp");

  private static final Pattern STRANGER_FOLDED = word("nguoi " + BIRTH_FOLDED + ".*(?<!\\p{L})hop");

  private OtherPersonChart() {}

  /** {@code question} in any form; sanitized (dates hidden) as the model would see it. */
  public static boolean asks(String question) {
    String match = QuestionNormalizer.intentForm(question == null ? "" : question);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    return CHART.matcher(match).find()
        || BORN.matcher(match).find()
        || STRANGER.matcher(match).find()
        || CHART_FOLDED.matcher(unaccented).find()
        || BORN_FOLDED.matcher(unaccented).find()
        || STRANGER_FOLDED.matcher(unaccented).find();
  }
}
