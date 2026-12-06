package dev.platform.readingastro.adapter.config;

import dev.platform.reading.core.application.site.KnowledgeKeyPolicy;
import dev.platform.readingastro.domain.AstroFacts;
import java.util.Set;
import java.util.regex.Pattern;

final class AstroKnowledgeKeyPolicy implements KnowledgeKeyPolicy {
  private static final String PLANET = "(" + String.join("|", AstroFacts.PLANETS) + ")";
  private static final String POINT = "(" + String.join("|", AstroFacts.PLANETS) + "|Asc|MC)";
  private static final String SIGN = "sign=(" + String.join("|", AstroFacts.SIGNS) + ")";
  private static final String HOUSE = "house=([1-9]|1[0-2])";
  private static final String PHASE = "phase=(" + String.join("|", AstroFacts.PHASES) + ")";
  private static final String ASPECT = "(" + String.join("|", AstroFacts.ASPECTS) + ")";
  private static final Pattern NATAL_ASPECT =
      Pattern.compile("astro:aspect=" + POINT + "-" + ASPECT + "-" + POINT);
  private static final Pattern KEYS =
      Pattern.compile(
          "astro:(?:frame=[a-z][a-z0-9_]*"
              + "|planet="
              + PLANET
              + ":(?:"
              + SIGN
              + "|"
              + HOUSE
              + ")"
              + "|angle=(?:Asc|MC):"
              + SIGN
              + "|transit:moon:(?:"
              + SIGN
              + "|"
              + HOUSE
              + "|"
              + PHASE
              + ")"
              + "|transit:aspect=(?:Sun|Moon|Mercury|Venus|Mars)-"
              + ASPECT
              + "-"
              + POINT
              + ")");

  @Override
  public boolean valid(String key) {
    var aspect = NATAL_ASPECT.matcher(key);
    if (aspect.matches()) {
      return aspect.group(1).compareTo(aspect.group(3)) < 0;
    }
    return KEYS.matcher(key).matches();
  }

  @Override
  public Set<String> langs() {
    return Set.of("vi", "en", "zh-Hant");
  }

  @Override
  public Set<String> topics() {
    return Set.of();
  }

  @Override
  public boolean validTopic(String topic) {
    return topic.matches("[a-z]+(?:-[a-z0-9]+)*");
  }
}
