package dev.platform.reading.tuvi.domain.qa;

import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Which knowledge passages may ground an answer: those of the topic's own palaces. Cung Mệnh's
 * passages describe the asker's personality, and a star's general text ({@code tuvi:star=<S>}, no
 * palace) does too; neither belongs in a health or career answer (manual test 2026-12-13: a Mệnh
 * personality passage in a health answer, a Tham Lang passage under Quan Lộc). Both are kept for a
 * question about the asker's own nature, or when Mệnh is the only palace. A chain left empty gives
 * no passage: nothing is put in its place.
 */
public final class PassageRelevance {

  /** A star's palace-free text: its personality. */
  private static final Pattern GENERIC_STAR = Pattern.compile("tuvi:star=[A-Za-z]+");

  private static final Pattern MENH = Pattern.compile("tuvi:(?:.*:)?palace=Menh(?::.*)?");

  private PassageRelevance() {}

  /**
   * The keys of {@code chain} (a palace lookup chain, in order) that may ground the answer; {@code
   * personal}: the asker's own nature is asked (or Mệnh is the only palace).
   */
  public static List<KnowledgeKey> relevant(List<KnowledgeKey> chain, boolean personal) {
    if (personal) {
      return chain;
    }
    if (chain.stream().anyMatch(k -> MENH.matcher(k.value()).matches())) {
      return List.of();
    }
    return withoutGeneric(chain);
  }

  /** {@code chain} without a star's palace-free text. */
  public static List<KnowledgeKey> withoutGeneric(List<KnowledgeKey> chain) {
    return chain.stream().filter(k -> !GENERIC_STAR.matcher(k.value()).matches()).toList();
  }
}
