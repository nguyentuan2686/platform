package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Golden corpus of realistic questions ({@code qa/intent-corpus.tsv}): accented, without
 * diacritics, teen-code, typos, very short and very long. A line hits when the primary intent, the
 * expected palaces and the timing flag all match. An intent written {@code ~id} is a known miss: it
 * is skipped here and counts against the hit rate.
 */
class QuestionIntentCorpusTest {

  static final double MIN_HIT_RATE = 0.90;
  static final int MIN_LINES = 150;
  static final int CURRENT_YEAR = 2026;

  record Line(
      int no, QaTopic topic, String intent, List<String> palaces, boolean timing, String q) {

    boolean knownMiss() {
      return intent.startsWith("~");
    }

    boolean hits() {
      String expected = knownMiss() ? intent.substring(1) : intent;
      return QuestionIntent.detect(q).primary().equals(expected)
          && TopicPalaces.palaces(topic, q, Optional.empty()).containsAll(palaces)
          && TimingIntent.detect(q, CURRENT_YEAR).timing() == timing;
    }

    @Override
    public String toString() {
      return "line " + no + " " + topic + " " + intent;
    }
  }

  static List<Line> corpus() throws IOException {
    List<Line> out = new ArrayList<>();
    try (var in =
        new BufferedReader(
            new InputStreamReader(
                QuestionIntentCorpusTest.class.getResourceAsStream("/qa/intent-corpus.tsv"),
                StandardCharsets.UTF_8))) {
      String row;
      int no = 0;
      while ((row = in.readLine()) != null) {
        no++;
        if (row.isBlank() || row.startsWith("#")) {
          continue;
        }
        String[] f = row.split("\t", 5);
        List<String> palaces = f[2].equals("-") ? List.of() : List.of(f[2].split(","));
        out.add(new Line(no, QaTopic.valueOf(f[0]), f[1], palaces, f[3].equals("y"), f[4].strip()));
      }
    }
    return out;
  }

  static Stream<Line> lines() throws IOException {
    return corpus().stream();
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("lines")
  void each_line_maps_to_its_intent_palaces_and_timing(Line line) {
    assumeFalse(line.knownMiss(), "known miss");
    String expected = line.intent();
    assertThat(QuestionIntent.detect(line.q()).primary()).as("intent").isEqualTo(expected);
    assertThat(TopicPalaces.palaces(line.topic(), line.q(), Optional.empty()))
        .as("palaces")
        .containsAll(line.palaces());
    assertThat(TimingIntent.detect(line.q(), CURRENT_YEAR).timing())
        .as("timing")
        .isEqualTo(line.timing());
  }

  @Test
  void hit_rate_is_reported_and_stays_high() throws IOException {
    List<Line> all = corpus();
    long hits = all.stream().filter(Line::hits).count();
    double rate = (double) hits / all.size();
    System.out.printf("qa intent corpus hit rate %d/%d = %.1f%%%n", hits, all.size(), rate * 100);
    all.stream()
        .filter(l -> !l.hits())
        .forEach(
            l ->
                System.out.printf(
                    "  miss %s -> %s timing=%s: %s%n",
                    l,
                    QuestionIntent.detect(l.q()).primary(),
                    TimingIntent.detect(l.q(), CURRENT_YEAR).timing(),
                    l.q()));
    assertThat(all).hasSizeGreaterThanOrEqualTo(MIN_LINES);
    assertThat(rate).isGreaterThanOrEqualTo(MIN_HIT_RATE);
  }

  @Test
  void every_intent_in_the_table_is_exercised() throws IOException {
    List<String> used = corpus().stream().map(l -> l.intent().replace("~", "")).toList();
    assertThat(used).containsAll(QuestionIntent.ids());
  }
}
