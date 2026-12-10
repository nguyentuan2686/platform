package dev.platform.llm.domain;

/** No provider could answer. */
public class AllProvidersExhaustedException extends RuntimeException {
  public AllProvidersExhaustedException() {
    super("no llm provider available");
  }
}
