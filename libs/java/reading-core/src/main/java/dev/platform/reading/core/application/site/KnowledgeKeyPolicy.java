package dev.platform.reading.core.application.site;

import java.util.Set;

/** Site rules for importing knowledge records. */
public interface KnowledgeKeyPolicy {
  boolean valid(String key);

  Set<String> langs();

  Set<String> topics();

  default boolean validTopic(String topic) {
    return topics().contains(topic);
  }
}
