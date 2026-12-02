package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict.Stage;
import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict.StageVerdict;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Level;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict.Reason;
import dev.platform.reading.tuvi.domain.verdict.Han;
import dev.platform.reading.tuvi.domain.verdict.Score10;
import dev.platform.reading.tuvi.domain.verdict.Trend;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * One topic over the life stages as scores (0–10, {@link Score10}) with the chart facts behind
 * them: the input of the one-sentence conclusion, worded by the model or {@link
 * TrajectoryTemplate}.
 */
public record Trajectory(QaTopic topic, List<Point> points) {

  /**
   * One stage: its ages (kept for the record, never said), level, 0–10 score and every scored fact,
   * strongest first.
   */
  public record Point(
      Stage stage, int fromAge, int toAge, Level level, int score, List<Reason> facts) {
    public Point {
      facts = List.copyOf(facts);
    }

    /** The hạn this stage may meet, from its score; empty at bình or better. */
    public Optional<Han> han() {
      return Han.of(score);
    }

    /**
     * What a wording of this stage must keep: its hạn ({@code hạn khá nặng}) else its level word.
     */
    String mustSay() {
      return han().map(Han::mustSayVi).orElse(level.wordVi());
    }
  }

  /** Words a wording never brings in on its own: the way past a hạn is an approved sentence. */
  static final String OVERCOME = "vượt qua";

  public Trajectory {
    points = List.copyOf(points);
  }

  public static Trajectory of(List<StageVerdict> stages) {
    QaTopic topic = stages.getFirst().topic();
    List<Point> points = new ArrayList<>();
    for (StageVerdict s : stages) {
      points.add(
          new Point(
              s.stage(), s.fromAge(), s.toAge(), s.level(), Score10.of(s.score()), s.facts()));
    }
    return new Trajectory(topic, points);
  }

  /** The rounded mean of the stage scores. */
  public int overall() {
    return (int) Math.round(points.stream().mapToInt(Point::score).average().orElse(5));
  }

  public Trend trend() {
    return Trend.of(points.stream().map(Point::score).toList());
  }

  /** Every distinct fact, strongest first, in stage order on equal weight. */
  public List<Reason> facts() {
    List<Reason> out = new ArrayList<>();
    for (Point p : points) {
      for (Reason r : p.facts()) {
        if (out.stream().noneMatch(o -> o.factVi().equals(r.factVi()))) {
          out.add(r);
        }
      }
    }
    out.sort(Comparator.comparingInt((Reason r) -> -Math.abs(r.points())));
    return out;
  }

  /**
   * What the model may say, one line each: every stage by its name (no ages) with its 0–10 score,
   * level and hạn, the whole life's score and trend, and at most three chart facts (or that there
   * is none to name).
   */
  public List<String> factLines() {
    List<String> out = new ArrayList<>();
    for (Point p : points) {
      out.add(
          p.stage().wordVi()
              + ": "
              + p.score()
              + "/10, "
              + p.level().wordVi()
              + p.han().map(h -> ", " + h.phraseVi()).orElse(""));
    }
    out.add("cả đời: " + overall() + "/10, xu hướng: " + TrajectoryTemplate.shape(trend()));
    List<String> named =
        facts().stream()
            .filter(r -> !"none".equals(r.code()))
            .limit(3)
            .map(Reason::factVi)
            .toList();
    out.add(
        named.isEmpty()
            ? "sự kiện lá số: không có sự kiện nổi bật, không nêu lý do"
            : "sự kiện lá số: " + String.join("; ", named));
    return out;
  }

  /**
   * What a wording must keep, each once, in stage order: a stage's hạn ({@code hạn khá nặng}) where
   * it has one, else its level word.
   */
  public List<String> mustSay() {
    return points.stream().map(Point::mustSay).distinct().toList();
  }

  /**
   * What a wording must not say: a hạn weight no stage has ({@code gặp hạn} at all when none has
   * one) and the way past a hạn, which only an approved sentence gives.
   */
  public List<String> mustNotSay() {
    List<Han> had = points.stream().flatMap(p -> p.han().stream()).distinct().toList();
    List<String> out = new ArrayList<>();
    if (had.isEmpty()) {
      out.add("gặp hạn");
    }
    for (Han h : Han.values()) {
      if (!had.contains(h)) {
        out.add(h.mustSayVi());
      }
    }
    out.add(OVERCOME);
    return out;
  }

  /** Whether some stage may meet a heavy hạn: the reading then adds the approved way past it. */
  public boolean heavyHan() {
    return points.stream().anyMatch(p -> p.han().filter(h -> h == Han.NANG).isPresent());
  }

  /** The strongest fact that every stage holds, else empty. */
  Optional<Reason> sharedFact() {
    return points.getFirst().facts().stream()
        .filter(r -> points.stream().allMatch(p -> holds(p, r)))
        .findFirst();
  }

  static boolean holds(Point p, Reason r) {
    return p.facts().stream().anyMatch(o -> o.factVi().equals(r.factVi()));
  }
}
