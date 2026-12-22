package dev.platform.reading.tuvi.application.folk;

import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.folk.BatHan;
import dev.platform.reading.tuvi.domain.folk.CuuDieu;
import dev.platform.reading.tuvi.domain.folk.HoangOc;
import dev.platform.reading.tuvi.domain.folk.KimLau;
import dev.platform.reading.tuvi.domain.folk.TamTai;
import dev.platform.reading.tuvi.domain.folk.ThaiTueRelation;
import java.util.Objects;
import java.util.Optional;

/**
 * Wording of the folk age omens (dân gian) from {@code knowledge/tuvi/folk.vi.jsonl}. The part is
 * on only while the {@code tuvi:folk=Intro} record is approved: the file ships as draft until the
 * owner reviews it, and only approved records are served.
 */
public class FolkTexts {

  private static final String LANG = "vi";

  private final KnowledgePort knowledge;

  public FolkTexts(KnowledgePort knowledge) {
    this.knowledge = Objects.requireNonNull(knowledge, "knowledge");
  }

  /** Whether the folk part is on: the Intro record is approved. */
  public boolean enabled() {
    return find(KnowledgeKey.folkIntro()).isPresent();
  }

  /** The opening line; empty while the folk part is off. */
  public String intro() {
    return find(KnowledgeKey.folkIntro()).orElse("");
  }

  public Optional<String> tamTai(TamTai.Position position) {
    return omen(KnowledgeKey.folk(position));
  }

  public Optional<String> thaiTue(ThaiTueRelation relation) {
    return omen(KnowledgeKey.folk(relation));
  }

  public Optional<String> sao(CuuDieu star) {
    return omen(KnowledgeKey.folk(star));
  }

  public Optional<String> han(BatHan han) {
    return omen(KnowledgeKey.folk(han));
  }

  public Optional<String> kimLau(KimLau kimLau) {
    return omen(KnowledgeKey.folk(kimLau));
  }

  public Optional<String> hoangOc(HoangOc cung) {
    return omen(KnowledgeKey.folk(cung));
  }

  /**
   * An omen line, only while the gate is open: a record approved on its own (a partial flip in the
   * store) is never served past a draft Intro.
   */
  private Optional<String> omen(KnowledgeKey key) {
    return enabled() ? find(key) : Optional.empty();
  }

  private Optional<String> find(KnowledgeKey key) {
    return knowledge.find(key, LANG);
  }
}
