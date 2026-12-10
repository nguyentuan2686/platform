package dev.platform.llm.domain;

import java.util.List;

public record LlmRequest(
    List<LlmMessage> messages, int maxTokens, double temperature, LlmTier tier) {}
