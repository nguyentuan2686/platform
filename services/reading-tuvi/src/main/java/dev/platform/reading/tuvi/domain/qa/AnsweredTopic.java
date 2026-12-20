package dev.platform.reading.tuvi.domain.qa;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The topic a question is answered under: the chip the visitor picked, unless the question names
 * only other areas ({@link QuestionIntent}); then the strongest of them, in the intent order (a
 * life event before a relation or area, then the first mentioned). "Tình duyên năm sau như thế nào"
 * under Sức khỏe is a love question; "con tôi học hành thế nào" under Tình duyên a family one
 * (manual test 2026-12-13: two named areas kept the chip). A question naming the chip (among
 * others) or no area keeps the chip. An area spanning chips (business is career and money, a house
 * is a home and an asset) keeps a chip it spans. Travel and colleagues name no chip. A question
 * about the year's luck alone is Vận năm. A parent's, child's or sibling's health is Gia đạo: the
 * chart reads it from the family palaces, never from the asker's own Tật Ách.
 */
public final class AnsweredTopic {

  /** The chips of each area intent, the default first; intents not listed name no chip. */
  private static final Map<String, List<QaTopic>> AREA =
      Map.ofEntries(
          Map.entry("love", List.of(QaTopic.TinhDuyen)),
          Map.entry("marriage", List.of(QaTopic.TinhDuyen)),
          Map.entry("spouse", List.of(QaTopic.TinhDuyen)),
          Map.entry("breakup", List.of(QaTopic.TinhDuyen)),
          Map.entry("money", List.of(QaTopic.TaiLoc)),
          Map.entry("job_change", List.of(QaTopic.SuNghiep)),
          Map.entry("job_search", List.of(QaTopic.SuNghiep)),
          Map.entry("promotion", List.of(QaTopic.SuNghiep)),
          Map.entry("career", List.of(QaTopic.SuNghiep)),
          Map.entry("study", List.of(QaTopic.SuNghiep)),
          Map.entry("business", List.of(QaTopic.SuNghiep, QaTopic.TaiLoc)),
          Map.entry("health", List.of(QaTopic.SucKhoe)),
          Map.entry("parents", List.of(QaTopic.GiaDao)),
          Map.entry("children", List.of(QaTopic.GiaDao)),
          Map.entry("siblings", List.of(QaTopic.GiaDao)),
          // a house is a home (Điền Trạch under Gia đạo), and an asset under Tài lộc
          Map.entry("property", List.of(QaTopic.GiaDao, QaTopic.TaiLoc)),
          Map.entry("house_move", List.of(QaTopic.GiaDao)));

  private static final String LUCK = "luck";
  private static final String HEALTH = "health";

  /** Relatives whose health is a family (Gia đạo) question. */
  private static final Set<String> RELATIVES = Set.of("parents", "children", "siblings");

  private AnsweredTopic() {}

  /** {@code question} in any form (sanitized or normalized). */
  public static QaTopic of(QaTopic chip, String question) {
    QuestionIntent.Match match = QuestionIntent.detect(question);
    boolean relative = match.intents().stream().anyMatch(i -> RELATIVES.contains(i.id()));
    QaTopic strongest = null;
    boolean luck = false;
    for (QuestionIntent.Intent intent : match.intents()) {
      List<QaTopic> areas = AREA.get(intent.id());
      if (areas == null) {
        luck |= LUCK.equals(intent.id());
        continue;
      }
      // a relative's health is read from the family palaces, not the asker's Tật Ách
      if (HEALTH.equals(intent.id()) && relative) {
        areas = List.of(QaTopic.GiaDao);
      }
      if (areas.contains(chip)) {
        return chip;
      }
      if (strongest == null) {
        strongest = areas.getFirst();
      }
    }
    if (strongest != null) {
      return strongest;
    }
    return luck ? QaTopic.VanNam : chip;
  }
}
