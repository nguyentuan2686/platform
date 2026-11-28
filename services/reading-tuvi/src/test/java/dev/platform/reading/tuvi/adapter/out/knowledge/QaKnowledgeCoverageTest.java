package dev.platform.reading.tuvi.adapter.out.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.KeyCatalog;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.TopicPalaces;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every lookup a Q&A answer can make resolves to an approved snippet, so the extractive answer (and
 * the prompt) always has material: every topic x every palace it can select x every main star x
 * every brightness (and none), plus the palace without a main star. A star line falls back from
 * star+palace+brightness to star+palace to star; every palace also has its own generic line, and an
 * empty palace its {@code major=none} line. Prints how specific the material is at each level.
 */
class QaKnowledgeCoverageTest {

  static final Path KNOWLEDGE = Path.of("..", "..", "knowledge", "tuvi");

  static Set<String> approvedKeys() throws IOException {
    Set<String> keys = new HashSet<>();
    try (Stream<Path> files = Files.walk(KNOWLEDGE)) {
      for (Path f : files.filter(p -> p.toString().endsWith(".jsonl")).toList()) {
        for (String line : Files.readAllLines(f)) {
          if (line.isBlank()) {
            continue;
          }
          JsonNode n = JsonMapper.shared().readTree(line);
          if (n.get("status").stringValue().equals("approved")) {
            keys.add(n.get("key").stringValue());
          }
        }
      }
    }
    return keys;
  }

  /** Every palace any topic can select: its base, any intent's palaces, any yearly palace. */
  static Set<String> selectablePalaces() {
    Set<String> out = new HashSet<>();
    for (QaTopic t : QaTopic.values()) {
      for (String yearly : KeyCatalog.PALACES) {
        out.addAll(TopicPalaces.palaces(t, "", Optional.of(yearly)));
      }
    }
    // intents add any palace: the full catalog is the safe superset
    out.addAll(KeyCatalog.PALACES);
    return out;
  }

  @Test
  void every_lookup_chain_resolves_to_an_approved_snippet() throws IOException {
    Set<String> keys = approvedKeys();
    assertThat(selectablePalaces()).containsExactlyInAnyOrderElementsOf(KeyCatalog.PALACES);

    List<String> missing = new ArrayList<>();
    int chains = 0;
    int atBrightness = 0;
    int atStarPalace = 0;
    int atStar = 0;
    for (QaTopic topic : QaTopic.values()) {
      for (String palace : selectablePalaces()) {
        chains += 2;
        check(keys, missing, topic, List.of(KnowledgeKey.palace(palace)));
        check(keys, missing, topic, List.of(KnowledgeKey.palaceNoMajor(palace)));
        for (String star : KeyCatalog.MAJOR_STARS) {
          List<String> levels = new ArrayList<>(KeyCatalog.BRIGHTNESS);
          levels.add(null);
          for (String brightness : levels) {
            List<KnowledgeKey> chain = new ArrayList<>();
            if (brightness != null) {
              chain.add(KnowledgeKey.star(star, palace, brightness));
            }
            chain.add(KnowledgeKey.star(star, palace));
            chain.add(KnowledgeKey.star(star));
            chains++;
            String hit = check(keys, missing, topic, chain);
            if (hit == null) {
              continue;
            }
            if (brightness != null && hit.equals(chain.getFirst().value())) {
              atBrightness++;
            } else if (hit.equals(KnowledgeKey.star(star, palace).value())) {
              atStarPalace++;
            } else {
              atStar++;
            }
          }
        }
      }
    }
    int starChains = atBrightness + atStarPalace + atStar;
    System.out.printf(
        "qa knowledge coverage: %d/%d chains resolve; star lines most specific at"
            + " star+palace+brightness %d, star+palace %d, star %d%n",
        chains - missing.size(), chains, atBrightness, atStarPalace, atStar);
    assertThat(missing).as("unresolved chains (topic: keys)").isEmpty();
    assertThat(starChains).isPositive();
  }

  /** The first approved key of {@code chain}, or null (recorded as missing). */
  private static String check(
      Set<String> keys, List<String> missing, QaTopic topic, List<KnowledgeKey> chain) {
    for (KnowledgeKey k : chain) {
      if (keys.contains(k.value())) {
        return k.value();
      }
    }
    missing.add(topic + ": " + chain.stream().map(KnowledgeKey::value).toList());
    return null;
  }
}
