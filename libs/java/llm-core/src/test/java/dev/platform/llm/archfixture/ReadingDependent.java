package dev.platform.llm.archfixture;

import dev.platform.reading.archfixture.ReadingType;

/** Breaks the no-reading rule on purpose (ArchitectureRulesTest). */
public record ReadingDependent(ReadingType reading) {}
