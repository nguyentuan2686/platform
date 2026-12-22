package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.util.List;

/**
 * Chart-grounded context for one question: passage lookup chains, the palace facts, the flow data
 * of each year ({@code years}: the asked years, or this year for Vận năm), for timing questions the
 * {@code THỜI VẬN} lines (calendar years only), and the current year in Vietnam ({@code 0} =
 * unknown: no {@code NĂM NAY} line). {@code palaceChains.get(i)} are the lookup chains of {@code
 * facts.get(i)} (the extractive answer groups snippets by palace); empty when not built per palace.
 * {@code askedYears}: the years the question names; the answer must speak to each of them. {@code
 * lifeLine}: the topic's computed verdict over tuổi trẻ, trung niên and về già in approved words
 * ({@link TrajectoryTemplate}), for a question that names no year; empty when there is none. {@code
 * yearLines}: per year in order, the {@link ThaiTueLines} line and (folk part on) the {@link
 * FolkLines} line; empty when none.
 */
public record QaContext(
    List<List<KnowledgeKey>> lookupChains,
    List<PalaceFact> facts,
    List<YearFact> years,
    int currentYear,
    List<String> timing,
    List<List<List<KnowledgeKey>>> palaceChains,
    List<Integer> askedYears,
    String lifeLine,
    List<String> yearLines) {

  public QaContext {
    years = List.copyOf(years);
    askedYears = List.copyOf(askedYears);
    lifeLine = lifeLine == null ? "" : lifeLine.strip();
    yearLines = yearLines == null ? List.of() : List.copyOf(yearLines);
  }

  /** Without year lines. */
  public QaContext(
      List<List<KnowledgeKey>> lookupChains,
      List<PalaceFact> facts,
      List<YearFact> years,
      int currentYear,
      List<String> timing,
      List<List<List<KnowledgeKey>>> palaceChains,
      List<Integer> askedYears,
      String lifeLine) {
    this(
        lookupChains,
        facts,
        years,
        currentYear,
        timing,
        palaceChains,
        askedYears,
        lifeLine,
        List.of());
  }

  /** Without a life line. */
  public QaContext(
      List<List<KnowledgeKey>> lookupChains,
      List<PalaceFact> facts,
      List<YearFact> years,
      int currentYear,
      List<String> timing,
      List<List<List<KnowledgeKey>>> palaceChains,
      List<Integer> askedYears) {
    this(lookupChains, facts, years, currentYear, timing, palaceChains, askedYears, "");
  }

  /** No year asked. */
  public QaContext(
      List<List<KnowledgeKey>> lookupChains,
      List<PalaceFact> facts,
      List<YearFact> years,
      int currentYear,
      List<String> timing) {
    this(lookupChains, facts, years, currentYear, timing, List.of(), List.of());
  }

  /** The same context with {@code line} as its life line. */
  public QaContext withLifeLine(String line) {
    return new QaContext(
        lookupChains, facts, years, currentYear, timing, palaceChains, askedYears, line, yearLines);
  }

  /** The same context with {@code lines} as its year lines. */
  public QaContext withYearLines(List<String> lines) {
    return new QaContext(
        lookupChains, facts, years, currentYear, timing, palaceChains, askedYears, lifeLine, lines);
  }
}
