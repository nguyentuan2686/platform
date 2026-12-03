package dev.platform.reading.tuvi.adapter.config;

import dev.platform.reading.core.application.site.KnowledgeKeyPolicy;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.util.Set;

final class TuviKnowledgeKeyPolicy implements KnowledgeKeyPolicy {
  @Override
  public boolean valid(String key) {
    return KnowledgeKey.isValid(key);
  }

  @Override
  public Set<String> langs() {
    return Set.of("vi");
  }

  @Override
  public Set<String> topics() {
    return Set.of("tinh-cach", "tinh-duyen", "su-nghiep", "tai-loc", "suc-khoe", "van-han");
  }
}
