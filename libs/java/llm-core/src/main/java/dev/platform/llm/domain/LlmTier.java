package dev.platform.llm.domain;

/** FREE_ONLY reaches only providers that serve the free tier; ANY may use every provider. */
public enum LlmTier {
  FREE_ONLY,
  ANY
}
