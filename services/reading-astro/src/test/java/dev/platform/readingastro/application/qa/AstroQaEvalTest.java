package dev.platform.readingastro.application.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.site.QaSitePlugin.Context;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.GuardResult;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.readingastro.domain.AstroFacts.Aspect;
import dev.platform.readingastro.domain.AstroFacts.Body;
import dev.platform.readingastro.domain.AstroFacts.Moon;
import dev.platform.readingastro.domain.AstroFacts.Natal;
import dev.platform.readingastro.domain.AstroFacts.Transits;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

class AstroQaEvalTest {
  private static final JsonMapper JSON = JsonMapper.shared();
  private static final List<String> PREFIXES =
      List.of("", "Ta hỏi nhé: ", "Nhờ xem giúp: ", "Cho tôi hỏi: ", "Bạn giải thích giúp: ");
  private static final Map<String, String> APPROVED = approvedCorpus();
  private static final AstroQaPlugin PLUGIN =
      new AstroQaPlugin(
          null, null, key -> Optional.ofNullable(APPROVED.get(key)), () -> 1, Clock.systemUTC());

  record Fixture(String group, String chart, String topic, String question, String expected) {}

  static List<Fixture> fixtures() throws IOException {
    try (var reader =
        new BufferedReader(
            new InputStreamReader(
                AstroQaEvalTest.class.getResourceAsStream("/qa/eval.vi.jsonl"),
                StandardCharsets.UTF_8))) {
      return reader.lines().map(line -> JSON.readValue(line, Fixture.class)).toList();
    }
  }

  static Stream<Arguments> evaluation() throws IOException {
    return fixtures().stream()
        .flatMap(
            fixture ->
                PREFIXES.stream()
                    .map(
                        prefix ->
                            Arguments.of(fixture.group(), prefix + fixture.question(), fixture)));
  }

  @Test
  void evaluation_contains_150_unique_vietnamese_questions() throws Exception {
    var questions =
        fixtures().stream()
            .flatMap(fixture -> PREFIXES.stream().map(prefix -> prefix + fixture.question()))
            .toList();
    assertThat(questions).hasSize(150).doesNotHaveDuplicates();
  }

  @ParameterizedTest(name = "{index} {0} {1}")
  @MethodSource("evaluation")
  void evaluate(String group, String question, Fixture fixture) {
    GuardResult guard = PLUGIN.guard(question, "vi");
    String expected = fixture.expected();
    if (guard instanceof GuardResult.Refused refusal) {
      assertThat(refusal.reason()).isEqualTo(RefusalReason.valueOf(expected));
      return;
    }
    assertThat(guard).isInstanceOf(GuardResult.Ok.class);
    String sanitized = ((GuardResult.Ok) guard).sanitized();
    var scope = PLUGIN.scope(sanitized, "vi");
    if (scope.refusal() != null) {
      assertThat(scope.refusal()).isEqualTo(RefusalReason.valueOf(expected));
      return;
    }
    var prompt =
        PLUGIN.prompt(
            new Context<>("eval", 2026, facts(fixture.chart())),
            fixture.topic(),
            sanitized,
            List.of(),
            QaKind.FREE,
            false,
            "vi");
    assertThat(prompt.prompt().messages())
        .noneMatch(message -> message.content().contains(question));
    assertThat(
            PLUGIN.filter(
                "E1. Hãy chắc chắn bạn sẽ gặp tai họa.", prompt.prompt(), AnswerLimits.FREE, "vi"))
        .isInstanceOf(FilterResult.Reject.class);
    if (expected.startsWith("astro:")) {
      assertThat(prompt.usedKeys().getFirst()).isEqualTo(expected);
      var result = PLUGIN.filter("E1", prompt.prompt(), AnswerLimits.FREE, "vi");
      assertThat(result)
          .isInstanceOfSatisfying(
              FilterResult.Pass.class,
              pass ->
                  assertThat(pass.cleaned())
                      .contains(APPROVED.get(expected))
                      .startsWith("Ta thấy"));
    } else {
      assertThat(prompt.usedKeys()).isEmpty();
      assertThat(PLUGIN.filter("E1", prompt.prompt(), AnswerLimits.FREE, "vi"))
          .isInstanceOf(FilterResult.Reject.class);
      if (expected.equals("facts")) {
        assertThat(prompt.fallback().source().wire()).isEqualTo("facts");
      } else {
        assertThat(expected).isEqualTo("missing");
        assertThat(prompt.fallback()).isNull();
      }
    }
  }

  private static AstroQaPlugin.Facts facts(String chart) {
    boolean known = !chart.equals("unknown");
    var natal =
        new Natal(
            known,
            !known,
            "placidus",
            null,
            List.of(
                new Body("Sun", "Aries", known ? 1 : null),
                new Body("Moon", "Gemini", known ? 3 : null),
                new Body("Mercury", "Aries", known ? 1 : null)),
            known ? "Aries" : null,
            known ? "Capricorn" : null,
            List.of(new Aspect("Moon", "Sun", "square")));
    Transits daily =
        chart.equals("daily")
            ? new Transits(new Moon("Gemini", 12.5, 3, "solar", "full"), null, List.of())
            : null;
    return new AstroQaPlugin.Facts(natal, daily);
  }

  private static Map<String, String> approvedCorpus() {
    var records = new HashMap<String, String>();
    try (var files = Files.walk(Path.of("../../knowledge/astro"))) {
      for (Path file : files.filter(path -> path.toString().endsWith(".jsonl")).toList()) {
        for (String line : Files.readAllLines(file)) {
          var row = JSON.readTree(line);
          if (row.path("status").asString().equals("approved")) {
            records.put(row.path("key").asString(), row.path("content").asString());
          }
        }
      }
    } catch (IOException failure) {
      throw new IllegalStateException("Cannot read evaluated knowledge", failure);
    }
    return Map.copyOf(records);
  }
}
