package dev.platform.reading.core.archfixture.domain;

import tools.jackson.databind.JsonNode;

public record JacksonLeakingDomain(JsonNode node) {}
