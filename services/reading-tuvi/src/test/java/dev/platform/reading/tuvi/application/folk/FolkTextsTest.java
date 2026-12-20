package dev.platform.reading.tuvi.application.folk;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.folk.BatHan;
import dev.platform.reading.tuvi.domain.folk.CuuDieu;
import dev.platform.reading.tuvi.domain.folk.HoangOc;
import dev.platform.reading.tuvi.domain.folk.KimLau;
import dev.platform.reading.tuvi.domain.folk.TamTai;
import dev.platform.reading.tuvi.domain.folk.ThaiTueRelation;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FolkTextsTest {

  /** Knowledge serving only the given approved texts, in Vietnamese. */
  private static KnowledgePort knowledge(Map<String, String> approved) {
    return new KnowledgePort() {
      @Override
      public Optional<String> find(KnowledgeKey key, String lang) {
        return "vi".equals(lang)
            ? Optional.ofNullable(approved.get(key.value()))
            : Optional.empty();
      }

      @Override
      public long version() {
        return 1;
      }
    };
  }

  @Test
  void without_an_approved_intro_the_folk_part_is_off() {
    // the rest of the file approved does not open the gate: only the Intro record does
    FolkTexts texts = new FolkTexts(knowledge(Map.of("tuvi:folk=Sao:name=KeDo", "Kế Đô")));
    assertThat(texts.enabled()).isFalse();
    assertThat(texts.intro()).isEmpty();
  }

  @Test
  void an_approved_omen_is_not_served_while_the_intro_gate_is_closed() {
    // a partial flip in the DB (admin console) must not leak a line past the gate
    Map<String, String> approved = new HashMap<>();
    approved.put("tuvi:folk=TamTai:pos=Giua", "TT giữa");
    approved.put("tuvi:folk=ThaiTue:rel=Xung", "xung");
    approved.put("tuvi:folk=Sao:name=KeDo", "Kế Đô");
    approved.put("tuvi:folk=Han:name=NguMo", "Ngũ Mộ");
    approved.put("tuvi:folk=KimLau:kind=LucSuc", "Lục Súc");
    approved.put("tuvi:folk=HoangOc:cung=TamDiaSat", "Tam Địa Sát");
    FolkTexts texts = new FolkTexts(knowledge(approved));

    assertThat(texts.enabled()).isFalse();
    assertThat(texts.tamTai(TamTai.Position.GIUA)).isEmpty();
    assertThat(texts.thaiTue(ThaiTueRelation.XUNG)).isEmpty();
    assertThat(texts.sao(CuuDieu.KE_DO)).isEmpty();
    assertThat(texts.han(BatHan.NGU_MO)).isEmpty();
    assertThat(texts.kimLau(KimLau.LUC_SUC)).isEmpty();
    assertThat(texts.hoangOc(HoangOc.TAM_DIA_SAT)).isEmpty();
  }

  @Test
  void with_an_approved_intro_it_is_on_and_reads_each_omen_by_its_key() {
    Map<String, String> approved = new HashMap<>();
    approved.put("tuvi:folk=Intro", "Mở");
    approved.put("tuvi:folk=TamTai:pos=Giua", "TT giữa");
    approved.put("tuvi:folk=ThaiTue:rel=Xung", "xung");
    approved.put("tuvi:folk=Sao:name=KeDo", "Kế Đô");
    approved.put("tuvi:folk=Han:name=NguMo", "Ngũ Mộ");
    approved.put("tuvi:folk=KimLau:kind=LucSuc", "Lục Súc");
    approved.put("tuvi:folk=HoangOc:cung=TamDiaSat", "Tam Địa Sát");
    FolkTexts texts = new FolkTexts(knowledge(approved));

    assertThat(texts.enabled()).isTrue();
    assertThat(texts.intro()).isEqualTo("Mở");
    assertThat(texts.tamTai(TamTai.Position.GIUA)).contains("TT giữa");
    assertThat(texts.thaiTue(ThaiTueRelation.XUNG)).contains("xung");
    assertThat(texts.sao(CuuDieu.KE_DO)).contains("Kế Đô");
    assertThat(texts.sao(CuuDieu.LA_HAU)).isEmpty();
    assertThat(texts.han(BatHan.NGU_MO)).contains("Ngũ Mộ");
    assertThat(texts.kimLau(KimLau.LUC_SUC)).contains("Lục Súc");
    assertThat(texts.hoangOc(HoangOc.TAM_DIA_SAT)).contains("Tam Địa Sát");
    assertThat(texts.hoangOc(HoangOc.NHAT_CAT)).isEmpty();
  }
}
