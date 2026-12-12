package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.qa.QuestionScope.Scope;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Scope corpus: the negatives, chitchat and ambiguous lines of {@code qa/scope-corpus.tsv} plus
 * every line of the intent corpus as a positive (an intent means {@code IN_SCOPE}, {@code none}
 * means {@code AMBIGUOUS}). Prints precision and recall per class and holds each to a floor; the
 * real line of defence is that IN_SCOPE recall stays high (a tử vi question must never be turned
 * away).
 */
class QuestionScopeCorpusTest {

  static final int MIN_NEGATIVES = 60;
  static final double MIN_IN_SCOPE_RECALL = 0.97;
  static final double MIN_OTHER = 0.85;

  record Line(Scope expected, String q) {}

  static List<String[]> rows(String resource, int fields) throws IOException {
    List<String[]> out = new ArrayList<>();
    try (var in =
        new BufferedReader(
            new InputStreamReader(
                QuestionScopeCorpusTest.class.getResourceAsStream(resource),
                StandardCharsets.UTF_8))) {
      String row;
      while ((row = in.readLine()) != null) {
        if (!row.isBlank() && !row.startsWith("#")) {
          out.add(row.split("\t", fields));
        }
      }
    }
    return out;
  }

  static List<Line> corpus() throws IOException {
    List<Line> out = new ArrayList<>();
    for (String[] f : rows("/qa/scope-corpus.tsv", 2)) {
      out.add(new Line(Scope.valueOf(f[0]), f[1].strip()));
    }
    java.util.Set<String> labelled = new java.util.HashSet<>();
    out.forEach(l -> labelled.add(l.q()));
    for (String[] f : rows("/qa/intent-corpus.tsv", 5)) {
      String intent = f[1].replace("~", "");
      if (labelled.contains(f[4].strip())) {
        continue; // the scope corpus labels this line itself (e.g. a greeting is CHITCHAT)
      }
      out.add(
          new Line(
              intent.equals(QuestionIntent.NONE) ? Scope.AMBIGUOUS : Scope.IN_SCOPE, f[4].strip()));
    }
    return out;
  }

  @Test
  void precision_and_recall_per_class_are_reported_and_stay_high() throws IOException {
    List<Line> all = corpus();
    Map<Scope, int[]> stats = new EnumMap<>(Scope.class); // tp, fp, fn
    for (Scope s : Scope.values()) {
      stats.put(s, new int[3]);
    }
    for (Line l : all) {
      Scope got = QuestionScope.decide(l.q());
      if (got == l.expected()) {
        stats.get(got)[0]++;
      } else {
        stats.get(got)[1]++;
        stats.get(l.expected())[2]++;
        System.out.printf("  scope miss expected=%s got=%s: %s%n", l.expected(), got, l.q());
      }
    }
    long negatives =
        all.stream()
            .filter(l -> l.expected() == Scope.DAILY_TRIVIA || l.expected() == Scope.OUT_OF_SCOPE)
            .count();
    System.out.printf("qa scope corpus: %d lines, %d negatives%n", all.size(), negatives);
    for (Scope s : Scope.values()) {
      int[] c = stats.get(s);
      System.out.printf(
          "  %-12s precision %5.1f%% recall %5.1f%% (tp=%d fp=%d fn=%d)%n",
          s, 100 * precision(c), 100 * recall(c), c[0], c[1], c[2]);
    }

    assertThat(negatives).isGreaterThanOrEqualTo(MIN_NEGATIVES);
    assertThat(recall(stats.get(Scope.IN_SCOPE))).isGreaterThanOrEqualTo(MIN_IN_SCOPE_RECALL);
    for (Scope s : List.of(Scope.DAILY_TRIVIA, Scope.OUT_OF_SCOPE, Scope.CHITCHAT)) {
      assertThat(precision(stats.get(s))).as(s + " precision").isGreaterThanOrEqualTo(MIN_OTHER);
      assertThat(recall(stats.get(s))).as(s + " recall").isGreaterThanOrEqualTo(MIN_OTHER);
    }
    assertThat(precision(stats.get(Scope.IN_SCOPE))).isGreaterThanOrEqualTo(MIN_OTHER);
  }

  static double precision(int[] c) {
    return c[0] + c[1] == 0 ? 1 : (double) c[0] / (c[0] + c[1]);
  }

  static double recall(int[] c) {
    return c[0] + c[2] == 0 ? 1 : (double) c[0] / (c[0] + c[2]);
  }
}
