package dev.platform.reading.tuvi.application.phrasing;

import java.util.List;
import java.util.Set;

/**
 * One computed conclusion to put into natural words: {@code facts} are the only things the model
 * may say (scores, trend, chart facts, one line each), {@code draft} is the template sentence it
 * rewrites and the fallback when it fails, {@code mustSay} the level and hạn words the result keeps
 * and {@code mustNotName} the star and palace names it must not bring in (those of the chart not in
 * the facts) and the phrases it must not say (a hạn the item lacks, the way past a hạn). {@code id}
 * is ASCII letters, digits or underscores.
 */
public record PhrasingItem(
    String id,
    String subjectVi,
    List<String> facts,
    String draft,
    List<String> mustSay,
    Set<String> mustNotName) {

  public PhrasingItem {
    if (!id.matches("[A-Za-z0-9_]+")) {
      throw new IllegalArgumentException("bad phrasing id");
    }
    facts = List.copyOf(facts);
    mustSay = List.copyOf(mustSay);
    mustNotName = Set.copyOf(mustNotName);
  }
}
