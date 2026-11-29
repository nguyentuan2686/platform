package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict.Stage;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Reason;
import dev.platform.reading.tuvi.domain.verdict.Trend;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * The fallback conclusion of a {@link Trajectory} when the model is not used: one sentence that
 * says the trend, the stages grouped by level (a level shared by neighbouring stages is said once)
 * and at most one concrete "vì ..." fact, attached to the stage it explains. Each level is worded
 * by its outcome clause from the knowledge base; without one for a needed level there is no
 * sentence.
 */
public final class TrajectoryTemplate {

  private static final Map<QaTopic, String> SUBJECT =
      Map.of(
          QaTopic.TinhDuyen, "tình duyên",
          QaTopic.SuNghiep, "sự nghiệp",
          QaTopic.TaiLoc, "tài lộc",
          QaTopic.SucKhoe, "sức khỏe",
          QaTopic.GiaDao, "gia đạo",
          QaTopic.VanNam, "vận chung");

  private static final Map<Trend, String> SHAPE =
      Map.of(
          Trend.RISING, "càng về sau càng tốt",
          Trend.FALLING, "về sau có phần chững lại",
          Trend.DIP, "giữa đời có lúc chững lại rồi tốt lên",
          Trend.PEAK, "giữa đời là lúc tốt nhất",
          Trend.FLAT, "cả đời đều đều");

  private TrajectoryTemplate() {}

  /** What the topic is called in a sentence ({@code vận chung} for the Mệnh palace). */
  public static String subject(QaTopic topic) {
    return SUBJECT.get(topic);
  }

  /** The trend in words, as the template says it. */
  public static String shape(Trend trend) {
    return SHAPE.get(trend);
  }

  public static Optional<String> sentence(Trajectory t, Function<Level, Optional<String>> clause) {
    List<List<Trajectory.Point>> groups = groups(t.points());
    StringBuilder sb = new StringBuilder(capitalize(subject(t.topic()))).append(" của con ");
    if (groups.size() == 1) {
      Level level = groups.getFirst().getFirst().level();
      Optional<String> c = clause.apply(level).map(TrajectoryTemplate::clause);
      if (c.isEmpty()) {
        return Optional.empty();
      }
      sb.append("cả đời đều ở mức ").append(level.wordVi()).append(": ").append(c.get());
      // a whole-life sentence gives only a fact every stage holds (a one-stage fact would mislead)
      t.sharedFact().ifPresent(r -> because(sb, r));
      return Optional.of(sb.append('.').toString());
    }
    List<Integer> groupScores =
        groups.stream()
            .map(
                g ->
                    (int)
                        Math.round(
                            g.stream().mapToInt(Trajectory.Point::score).average().orElse(5)))
            .toList();
    sb.append(SHAPE.get(Trend.of(groupScores))).append(": ");
    Optional<Reason> strongest = t.facts().stream().findFirst();
    boolean placed = false;
    for (int i = 0; i < groups.size(); i++) {
      List<Trajectory.Point> g = groups.get(i);
      Level level = g.getFirst().level();
      Optional<String> c = clause.apply(level).map(TrajectoryTemplate::clause);
      if (c.isEmpty()) {
        return Optional.empty();
      }
      if (i > 0) {
        sb.append("; ");
      }
      sb.append(label(g))
          .append(" (khoảng ")
          .append(g.getFirst().fromAge())
          .append('–')
          .append(g.getLast().toAge())
          .append(" tuổi) ")
          .append(level == Level.BINH ? "ở mức bình" : level.wordVi())
          .append(", ")
          .append(c.get());
      if (!placed
          && strongest.isPresent()
          && g.stream().anyMatch(p -> Trajectory.holds(p, strongest.get()))) {
        because(sb, strongest.get());
        placed = true;
      }
    }
    return Optional.of(sb.append('.').toString());
  }

  /** Neighbouring stages of the same level, in order. */
  static List<List<Trajectory.Point>> groups(List<Trajectory.Point> points) {
    List<List<Trajectory.Point>> out = new ArrayList<>();
    for (Trajectory.Point p : points) {
      if (!out.isEmpty() && out.getLast().getLast().level() == p.level()) {
        out.getLast().add(p);
      } else {
        out.add(new ArrayList<>(List.of(p)));
      }
    }
    return out;
  }

  private static String label(List<Trajectory.Point> g) {
    Set<Stage> s = EnumSet.noneOf(Stage.class);
    g.forEach(p -> s.add(p.stage()));
    if (s.equals(EnumSet.of(Stage.TIEN_VAN, Stage.TRUNG_VAN))) {
      return "từ nhỏ đến trung niên";
    }
    if (s.equals(EnumSet.of(Stage.TRUNG_VAN, Stage.HAU_VAN))) {
      return "từ trung niên về sau";
    }
    return switch (g.getFirst().stage()) {
      case TIEN_VAN -> "thuở nhỏ";
      case TRUNG_VAN -> "trung niên";
      case HAU_VAN -> "về già";
    };
  }

  private static void because(StringBuilder sb, Reason r) {
    if (!"none".equals(r.code())) {
      sb.append(", vì ").append(r.factVi());
    }
  }

  /** A knowledge-base sentence as a clause: no final stop, first letter lower case. */
  public static String clause(String sentence) {
    String s = sentence.strip();
    s = s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
  }

  private static String capitalize(String s) {
    return Character.toUpperCase(s.charAt(0)) + s.substring(1);
  }
}
