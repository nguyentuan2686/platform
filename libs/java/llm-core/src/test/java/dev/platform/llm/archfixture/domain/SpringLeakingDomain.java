package dev.platform.llm.archfixture.domain;

import org.springframework.core.env.Environment;

/** Breaks the domain rule on purpose (ArchitectureRulesTest). */
public record SpringLeakingDomain(Environment env) {}
