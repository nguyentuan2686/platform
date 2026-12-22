package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import java.util.regex.Pattern;

/**
 * Whether a question asks about the folk age omens (hạn theo tuổi dân gian). {@code direct}: it
 * names one (tam tai, sao hạn, sao chiếu mệnh, kim lâu, hoang ốc, năm tuổi, phạm or xung thái tuế),
 * so the year's folk line is read even without a named year. {@code wedding}: a marriage question
 * or Kim Lâu; {@code house}: building or repairing a house, or Hoang Ốc. Matched like {@link
 * QuestionIntent}: accented phrases on {@link QuestionNormalizer#intentForm}, folded phrases only
 * on the words typed without diacritics.
 */
public record FolkIntent(boolean direct, boolean wedding, boolean house) {

  /** "năm tuổi" but not "những năm tuổi trẻ". */
  private static final Pattern DIRECT =
      word(
          "tam tai|sao hạn|sao chiếu|kim lâu|hoang ốc|năm tuổi"
              + FolkGrounding.NOT_LIFE_STAGE
              + "|phạm thái tuế"
              + "|xung thái tuế");

  private static final Pattern DIRECT_FOLDED =
      word(
          "tam tai|sao han|sao chieu|kim lau|hoang oc|nam tuoi(?! (?:tre|gia|tho|trung nien|xe|doi muoi|hai muoi|ba muoi"
              + "|bon muoi|nam muoi|sau muoi|bay muoi|\\d{1,2}(?!\\d)))|pham thai tue"
              + "|xung thai tue");

  private static final Pattern KIM_LAU = word("kim lâu");
  private static final Pattern KIM_LAU_FOLDED = word("kim lau");

  private static final Pattern HOUSE =
      word("làm nhà|xây nhà|dựng nhà|cất nhà|động thổ|sửa nhà|hoang ốc");
  private static final Pattern HOUSE_FOLDED =
      word("lam nha|xay nha|dung nha|cat nha|dong tho|sua nha|hoang oc");

  /** The folk intent of {@code question} (any form; null reads as empty). */
  public static FolkIntent detect(String question) {
    String match = QuestionNormalizer.intentForm(question == null ? "" : question);
    String unaccented = QuestionNormalizer.unaccentedWords(match);
    boolean direct = found(DIRECT, DIRECT_FOLDED, match, unaccented);
    boolean wedding =
        QuestionIntent.detect(question).intents().stream().anyMatch(i -> i.id().equals("marriage"))
            || found(KIM_LAU, KIM_LAU_FOLDED, match, unaccented);
    boolean house = found(HOUSE, HOUSE_FOLDED, match, unaccented);
    return new FolkIntent(direct, wedding, house);
  }

  private static boolean found(Pattern accented, Pattern folded, String match, String unaccented) {
    return accented.matcher(match).find() || folded.matcher(unaccented).find();
  }
}
