package dev.platform.reading.tuvi.domain.qa;

import static dev.platform.reading.core.domain.qa.SafetyLexicon.word;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule {@code lifestage}: an answer may speak of trung niên or về già only when its prompt grounds
 * it, by a {@link PromptBuilder#LIFE} line or the same words in the material. Prod 2026-12-13: a
 * follow-up whose prompt had neither said "càng về trung niên và về già" out of nothing.
 */
public final class LifeStageGrounding {

  private static final List<String> STAGES = List.of("trung niên", "về già", "tuổi già");

  private static final Pattern STAGE = word(String.join("|", STAGES));

  private LifeStageGrounding() {}

  /** The first life-stage phrase of {@code answer} that {@code userMessage} does not ground. */
  public static Optional<String> ungrounded(String answer, String userMessage) {
    String prompt = userMessage == null ? "" : userMessage;
    if (prompt.lines().anyMatch(l -> l.startsWith(PromptBuilder.LIFE))) {
      return Optional.empty();
    }
    String given = prompt.toLowerCase(Locale.ROOT);
    Matcher m = STAGE.matcher(answer == null ? "" : answer.toLowerCase(Locale.ROOT));
    while (m.find()) {
      if (!given.contains(m.group())) {
        return Optional.of(m.group());
      }
    }
    return Optional.empty();
  }
}
