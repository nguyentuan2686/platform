package dev.platform.reading.tuvi.domain;

import dev.platform.reading.tuvi.domain.number.NapAm;
import dev.platform.reading.tuvi.domain.qa.LifeStageVerdict;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.trait.TraitSummary;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Builds the ordered, doctrine-free skeleton of a basic reading. Each {@link Line} lists knowledge
 * keys in priority order: the first key with a knowledge record wins; if none exists the caller
 * uses the {@code tuvi:frame=missing} frame (never invented text).
 */
public final class ReadingPlan {

  /** Palaces after Menh in the reading's fixed (Menh-relative) order, not chart (branch) order. */
  private static final List<String> AFTER_MENH =
      List.of(
          "PhuMau",
          "PhucDuc",
          "DienTrach",
          "QuanLoc",
          "NoBoc",
          "ThienDi",
          "TatAch",
          "TaiBach",
          "TuTuc",
          "PhuThe",
          "HuynhDe");

  private ReadingPlan() {}

  /** The topic a palace section concludes on with its life stages (tiền, trung, hậu vận). */
  private static final Map<String, QaTopic> STAGE_TOPICS =
      Map.of(
          "Menh", QaTopic.VanNam,
          "PhuThe", QaTopic.TinhDuyen,
          "QuanLoc", QaTopic.SuNghiep,
          "TaiBach", QaTopic.TaiLoc,
          "TatAch", QaTopic.SucKhoe,
          "PhuMau", QaTopic.GiaDao);

  /**
   * {@code titleFrame} is empty for sections without a title; {@code vars} fill its placeholders.
   * {@code stages} are the computed life-stage conclusions a topic palace opens with (empty for
   * other sections). {@code traits} (the scored personality summary) and {@code napAm} (the Mệnh
   * nạp âm reading) are set on {@code menh} only.
   */
  public record Section(
      String id,
      Optional<String> titleFrame,
      Map<String, String> vars,
      List<LifeStageVerdict.StageVerdict> stages,
      List<Line> lines,
      Optional<TraitSummary.Summary> traits,
      Optional<KnowledgeKey> napAm) {

    public Section {
      stages = List.copyOf(stages);
    }

    public Section(
        String id,
        Optional<String> titleFrame,
        Map<String, String> vars,
        List<LifeStageVerdict.StageVerdict> stages,
        List<Line> lines) {
      this(id, titleFrame, vars, stages, lines, Optional.empty(), Optional.empty());
    }
  }

  /**
   * {@code intro} marks the palace's generic introduction; the life-stage conclusions follow it
   * (the web lifts the introduction into its glossary of the twelve palaces).
   */
  public record Line(List<KnowledgeKey> lookupOrder, Map<String, String> vars, boolean intro) {

    public Line(List<KnowledgeKey> lookupOrder, Map<String, String> vars) {
      this(lookupOrder, vars, false);
    }
  }

  public static List<Section> basic(Chart chart) {
    List<Section> out = new ArrayList<>();
    out.add(palaceSection("menh", "menh_title", chart, chart.palace("Menh")));
    Palace than = chart.palace(chart.thanPalace());
    out.add(frameSection("than", "than_title", "than_intro", Map.of("palace", than.nameVi())));
    out.add(frameSection("cuc", "cuc_title", "cuc_intro", Map.of("cuc", chart.cucNameVi())));
    for (String key : AFTER_MENH) {
      out.add(palaceSection(key, "palace_title", chart, chart.palace(key)));
    }
    out.add(frameSection("disclaimer", null, "disclaimer", Map.of()));
    return out;
  }

  private static Section frameSection(
      String id, String title, String frame, Map<String, String> vars) {
    return new Section(
        id,
        Optional.ofNullable(title),
        vars,
        List.of(),
        List.of(new Line(List.of(KnowledgeKey.frame(frame)), vars)));
  }

  private static Section palaceSection(String id, String title, Chart chart, Palace p) {
    QaTopic topic = STAGE_TOPICS.get(p.key());
    boolean menh = p.key().equals("Menh");
    return new Section(
        id,
        Optional.of(title),
        Map.of("palace", p.nameVi()),
        topic == null ? List.of() : LifeStageVerdict.of(chart, topic),
        palaceLines(chart, p),
        menh ? TraitSummary.of(chart) : Optional.empty(),
        menh
            ? Optional.of(KnowledgeKey.napam(NapAm.key(chart.lunarBirthYear())))
            : Optional.empty());
  }

  /** The lookup lines of one palace (also used to pick Q&A passages); order is stable. */
  public static List<Line> palaceLines(Chart chart, Palace p) {
    String key = p.key();
    Map<String, String> palaceVar = Map.of("palace", p.nameVi());
    List<Line> lines = new ArrayList<>();
    lines.add(new Line(List.of(KnowledgeKey.palace(key)), palaceVar, true));
    if (p.major().isEmpty()) {
      lines.add(new Line(List.of(KnowledgeKey.palaceNoMajor(key)), palaceVar));
    }
    for (StarPlacement s : p.major()) {
      List<KnowledgeKey> order = new ArrayList<>();
      if (s.brightness() != null) {
        order.add(KnowledgeKey.star(s.key(), key, s.brightness()));
      }
      order.add(KnowledgeKey.star(s.key(), key));
      order.add(KnowledgeKey.star(s.key()));
      lines.add(
          new Line(
              order,
              Map.of(
                  "palace",
                  p.nameVi(),
                  "star",
                  s.nameVi(),
                  "brightness",
                  s.brightness() == null ? "" : s.brightness())));
    }
    List<StarPlacement> all = new ArrayList<>(p.major());
    all.addAll(p.minor());
    for (StarPlacement s : all) {
      if (s.mutagen() != null) {
        lines.add(
            new Line(
                List.of(KnowledgeKey.palaceTuhoa(key, s.mutagen())),
                Map.of("palace", p.nameVi(), "star", s.nameVi(), "tuhoa", s.mutagen())));
      }
    }
    if (chart.inTuan(p)) {
      lines.add(new Line(List.of(KnowledgeKey.palaceMark(key, "Tuan")), palaceVar));
    }
    if (chart.inTriet(p)) {
      lines.add(new Line(List.of(KnowledgeKey.palaceMark(key, "Triet")), palaceVar));
    }
    return lines;
  }
}
