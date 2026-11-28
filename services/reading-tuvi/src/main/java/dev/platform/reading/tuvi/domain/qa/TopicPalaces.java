package dev.platform.reading.tuvi.domain.qa;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Which palaces ground an answer: Menh, the topic's own palaces, then the palaces of the
 * sub-intents the question names ({@link QuestionIntent}).
 */
public final class TopicPalaces {

  static final int MAX_PALACES = 5;

  private TopicPalaces() {}

  /** {@code Menh} first, topic base list, intent palaces; distinct, at most five. */
  public static List<String> palaces(
      QaTopic topic, String normalizedQuestion, Optional<String> yearlyPalaceKey) {
    Set<String> out = new LinkedHashSet<>();
    out.add("Menh");
    out.addAll(base(topic, yearlyPalaceKey));
    out.addAll(QuestionIntent.detect(normalizedQuestion).palaces());
    List<String> list = new ArrayList<>(out);
    return List.copyOf(list.subList(0, Math.min(MAX_PALACES, list.size())));
  }

  private static List<String> base(QaTopic topic, Optional<String> yearlyPalaceKey) {
    return switch (topic) {
      case TinhDuyen -> List.of("PhuThe");
      case SuNghiep -> List.of("QuanLoc", "NoBoc");
      case TaiLoc -> List.of("TaiBach", "DienTrach");
      case SucKhoe -> List.of("TatAch");
      case GiaDao -> List.of("PhuMau", "HuynhDe", "TuTuc");
      case VanNam -> List.of(yearlyPalaceKey.orElse("ThienDi"));
    };
  }
}
