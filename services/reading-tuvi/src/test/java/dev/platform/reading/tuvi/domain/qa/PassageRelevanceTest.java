package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.util.List;
import org.junit.jupiter.api.Test;

class PassageRelevanceTest {

  private static final List<KnowledgeKey> TAT_ACH =
      List.of(
          KnowledgeKey.star("ThaiDuong", "TatAch", "Mieu"),
          KnowledgeKey.star("ThaiDuong", "TatAch"),
          KnowledgeKey.star("ThaiDuong"));

  private static final List<KnowledgeKey> MENH =
      List.of(
          KnowledgeKey.star("ThienTuong", "Menh", "Dac"),
          KnowledgeKey.star("ThienTuong", "Menh"),
          KnowledgeKey.star("ThienTuong"));

  @Test
  void a_topic_palace_keeps_its_own_passages_without_the_stars_personality_text() {
    assertThat(PassageRelevance.relevant(TAT_ACH, false))
        .containsExactly(TAT_ACH.get(0), TAT_ACH.get(1));
  }

  @Test
  void menh_chains_are_dropped_unless_the_asker_s_nature_is_asked() {
    assertThat(PassageRelevance.relevant(MENH, false)).isEmpty();
    assertThat(PassageRelevance.relevant(List.of(KnowledgeKey.palace("Menh")), false)).isEmpty();
    assertThat(PassageRelevance.relevant(MENH, true)).isEqualTo(MENH);
    assertThat(PassageRelevance.relevant(TAT_ACH, true)).isEqualTo(TAT_ACH);
  }

  @Test
  void other_palace_keys_stay() {
    List<KnowledgeKey> intro = List.of(KnowledgeKey.palace("TatAch"));
    assertThat(PassageRelevance.relevant(intro, false)).isEqualTo(intro);
    assertThat(PassageRelevance.withoutGeneric(List.of(KnowledgeKey.palaceTuhoa("TaiBach", "Loc"))))
        .hasSize(1);
  }
}
