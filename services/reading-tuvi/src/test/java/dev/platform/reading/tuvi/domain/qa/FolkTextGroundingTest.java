package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.folk.FolkAgeOmens;
import dev.platform.reading.tuvi.domain.number.Gender;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The shipped folk texts, whatever their status, against the answer rules: an answer that repeats a
 * text word for word passes the content rules and is grounded by the line of a person who has that
 * omen. So opening the gate is a data change only.
 */
class FolkTextGroundingTest {

  private static final Path FILE = Path.of("..", "..", "knowledge", "tuvi", "folk.vi.jsonl");

  private static Map<String, String> texts() throws Exception {
    Map<String, String> out = new HashMap<>();
    for (String line : Files.readAllLines(FILE)) {
      if (!line.isBlank()) {
        JsonNode n = JsonMapper.shared().readTree(line);
        out.put(n.get("key").asString(), n.get("content").asString());
      }
    }
    return out;
  }

  private static List<KnowledgeKey> keys(FolkAgeOmens o) {
    List<KnowledgeKey> keys = new ArrayList<>();
    o.thaiTue().forEach(r -> keys.add(KnowledgeKey.folk(r)));
    o.tamTai().ifPresent(t -> keys.add(KnowledgeKey.folk(t.position())));
    o.sao().ifPresent(s -> keys.add(KnowledgeKey.folk(s)));
    o.han().ifPresent(h -> keys.add(KnowledgeKey.folk(h)));
    o.kimLau().ifPresent(k -> keys.add(KnowledgeKey.folk(k)));
    o.hoangOc().ifPresent(h -> keys.add(KnowledgeKey.folk(h)));
    return keys;
  }

  @Test
  void every_text_repeated_in_an_answer_passes_the_filters() throws Exception {
    Map<String, String> texts = texts();
    Set<String> seen = new HashSet<>();
    for (int born = 1950; born <= 2010; born++) {
      for (Gender gender : Gender.values()) {
        for (int year = 2026; year <= 2037; year++) {
          FolkAgeOmens o = FolkAgeOmens.of(born, gender, year).orElseThrow();
          String prompt = "LÁ SỐ:\n" + FolkLines.line(o, year, true, true) + "\nCÂU HỎI:\nx";
          for (KnowledgeKey key : keys(o)) {
            String text = texts.get(key.value());
            assertThat(text).as(key.value()).isNotNull();
            assertThat(FolkGrounding.ungrounded(text, prompt)).as(key.value()).isEmpty();
            seen.add(key.value());
          }
        }
      }
    }
    seen.add(KnowledgeKey.folkIntro().value());
    assertThat(seen).isEqualTo(texts.keySet());
    texts.forEach((key, text) -> assertThat(AnswerFilter.contentRule(text)).as(key).isEmpty());
  }
}
