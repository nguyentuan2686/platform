package dev.platform.reading.tuvi.domain.qa;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The topic a question is answered under: the chip the visitor picked, unless the question clearly
 * names one other area ({@link QuestionIntent}). "Tình duyên năm sau như thế nào" under Sức khỏe is
 * a love question; a question naming the chip, several areas, or an area without a chip of its own
 * (business, study, travel, colleagues) keeps the chip. A question about the year's luck alone is
 * Vận năm. A parent's, child's or sibling's health is Gia đạo: the chart reads it from the family
 * palaces, never from the asker's own Tật Ách.
 */
public final class AnsweredTopic {

  /** The chip of each area intent; intents not listed (luck, self) name no area. */
  private static final Map<String, QaTopic> AREA =
      Map.ofEntries(
          Map.entry("love", QaTopic.TinhDuyen),
          Map.entry("marriage", QaTopic.TinhDuyen),
          Map.entry("spouse", QaTopic.TinhDuyen),
          Map.entry("breakup", QaTopic.TinhDuyen),
          Map.entry("money", QaTopic.TaiLoc),
          Map.entry("job_change", QaTopic.SuNghiep),
          Map.entry("job_search", QaTopic.SuNghiep),
          Map.entry("promotion", QaTopic.SuNghiep),
          Map.entry("career", QaTopic.SuNghiep),
          Map.entry("health", QaTopic.SucKhoe),
          Map.entry("parents", QaTopic.GiaDao),
          Map.entry("children", QaTopic.GiaDao),
          Map.entry("siblings", QaTopic.GiaDao),
          Map.entry("property", QaTopic.TaiLoc),
          Map.entry("house_move", QaTopic.GiaDao));

  private static final String LUCK = "luck";
  private static final String PROPERTY = "property";

  /** Relatives whose health is a family (Gia đạo) question. */
  private static final Set<String> RELATIVES = Set.of("parents", "children", "siblings");

  private AnsweredTopic() {}

  /** {@code question} in any form (sanitized or normalized). */
  public static QaTopic of(QaTopic chip, String question) {
    QuestionIntent.Match match = QuestionIntent.detect(question);
    Set<QaTopic> named = EnumSet.noneOf(QaTopic.class);
    boolean luck = false;
    for (QuestionIntent.Intent intent : match.intents()) {
      QaTopic area = AREA.get(intent.id());
      if (PROPERTY.equals(intent.id()) && chip == QaTopic.GiaDao) {
        // a house is an asset (Tài lộc) and a home (Gia đạo): under Gia đạo it stays a home
        area = QaTopic.GiaDao;
      }
      if (area != null) {
        named.add(area);
      } else if (!intent.palaces().isEmpty()) {
        // an area that spans chips (business is career and money): the chip decides
        return chip;
      } else if (LUCK.equals(intent.id())) {
        luck = true;
      }
    }
    if (named.isEmpty()) {
      return luck ? QaTopic.VanNam : chip;
    }
    // a relative's health is read from the family palaces, not the asker's Tật Ách
    if (named.contains(QaTopic.SucKhoe)
        && match.intents().stream().anyMatch(i -> RELATIVES.contains(i.id()))) {
      named.remove(QaTopic.SucKhoe);
      named.add(QaTopic.GiaDao);
      if (named.size() == 1) {
        return QaTopic.GiaDao;
      }
    }
    if (named.contains(chip) || named.size() > 1) {
      return chip;
    }
    return named.iterator().next();
  }
}
