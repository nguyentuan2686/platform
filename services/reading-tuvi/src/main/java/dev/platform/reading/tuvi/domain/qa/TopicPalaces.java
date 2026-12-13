package dev.platform.reading.tuvi.domain.qa;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Which palaces ground an answer: Mệnh, the palaces of the sub-intents the question names ({@link
 * QuestionIntent}), then the topic's own palaces. A question about a house under Gia đạo leads with
 * Điền Trạch, one about a child with Tử Tức (manual test 2026-12-13: Phụ Mẫu always led). Vận năm
 * keeps the year's palace first.
 */
public final class TopicPalaces {

  static final int MAX_PALACES = 5;

  private TopicPalaces() {}

  /**
   * {@code Menh} first, intent palaces, topic base list; distinct, at most five, the topic's main
   * palace always kept.
   */
  public static List<String> palaces(
      QaTopic topic, String normalizedQuestion, Optional<String> yearlyPalaceKey) {
    List<String> base = base(topic, yearlyPalaceKey);
    List<String> named = QuestionIntent.detect(normalizedQuestion).palaces();
    Set<String> out = new LinkedHashSet<>();
    out.add("Menh");
    if (topic == QaTopic.VanNam) {
      out.addAll(base);
      out.addAll(named);
    } else {
      out.addAll(named);
      out.addAll(base);
    }
    List<String> list = new ArrayList<>(out);
    List<String> capped = new ArrayList<>(list.subList(0, Math.min(MAX_PALACES, list.size())));
    String main = base.getFirst();
    if (!capped.contains(main)) {
      capped.set(capped.size() - 1, main);
    }
    return List.copyOf(capped);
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
