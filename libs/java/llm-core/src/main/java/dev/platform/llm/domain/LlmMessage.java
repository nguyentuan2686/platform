package dev.platform.llm.domain;

/** One chat message. */
public record LlmMessage(Role role, String content) {
  public enum Role {
    SYSTEM,
    USER,
    ASSISTANT
  }
}
