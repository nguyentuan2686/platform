package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.util.List;
import java.util.Optional;

/**
 * Chart-grounded context for one question: passage lookup chains, the palace facts, the yearly flow
 * fact, for timing questions the {@code THỜI VẬN} lines (calendar years only), and the current year
 * in Vietnam ({@code 0} = unknown: no {@code NĂM NAY} line). {@code palaceChains.get(i)} are the
 * lookup chains of {@code facts.get(i)} (the extractive answer groups snippets by palace); empty
 * when not built per palace.
 */
public record QaContext(
    List<List<KnowledgeKey>> lookupChains,
    List<PalaceFact> facts,
    Optional<String> yearlyFact,
    int currentYear,
    List<String> timing,
    List<List<List<KnowledgeKey>>> palaceChains) {

  public QaContext(
      List<List<KnowledgeKey>> lookupChains,
      List<PalaceFact> facts,
      Optional<String> yearlyFact,
      int currentYear,
      List<String> timing) {
    this(lookupChains, facts, yearlyFact, currentYear, timing, List.of());
  }
}
