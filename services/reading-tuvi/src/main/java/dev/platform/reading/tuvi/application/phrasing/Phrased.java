package dev.platform.reading.tuvi.application.phrasing;

import java.util.Map;

/**
 * The accepted wordings by item id; an item without one keeps its draft. {@code settled} is false
 * when no model could be asked (quota, outage): the caller should not cache the result, so a later
 * call can still get the model's wording.
 */
public record Phrased(Map<String, String> texts, boolean settled) {

  public Phrased {
    texts = Map.copyOf(texts);
  }

  public static Phrased none() {
    return new Phrased(Map.of(), true);
  }
}
