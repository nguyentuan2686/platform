package dev.platform.reading.tuvi.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.reading.tuvi.application.year.YearOverviewService;
import dev.platform.reading.tuvi.domain.number.NapAm;
import java.util.List;

/**
 * JSON of {@code GET /tuvi/year/{year}} (schema {@code YearOverview}). {@code folk} is always
 * written, {@code null} while the folk part is off. {@code lunar_year} and {@code lunar_can_chi}
 * say which lunar year the parts are read for (before Tết: the previous one); left out when
 * unknown.
 */
record YearOverviewResponse(
    int year,
    @JsonProperty("can_chi") String canChi,
    @JsonInclude(JsonInclude.Include.NON_NULL) @JsonProperty("lunar_year") Integer lunarYear,
    @JsonInclude(JsonInclude.Include.NON_NULL) @JsonProperty("lunar_can_chi") String lunarCanChi,
    @JsonProperty("flow_palace") String flowPalace,
    List<Area> areas,
    @JsonProperty("thai_tue") List<LuuStar> thaiTue,
    @JsonInclude(JsonInclude.Include.ALWAYS) Folk folk) {

  record Area(
      String topic,
      String level,
      @JsonProperty("level_vi") String levelVi,
      String summary,
      List<String> reasons) {}

  /** {@code text} is {@code null} when the knowledge base serves no reading of the star. */
  record LuuStar(
      String star,
      @JsonProperty("name_vi") String nameVi,
      String palace,
      @JsonInclude(JsonInclude.Include.ALWAYS) String text) {}

  record Folk(String intro, List<FolkItem> items) {}

  record FolkItem(String kind, String label, String text) {}

  static YearOverviewResponse from(YearOverviewService.Overview o) {
    return new YearOverviewResponse(
        o.year(),
        o.canChi(),
        o.lunarYear().orElse(null),
        o.lunarYear().map(NapAm::canChi).orElse(null),
        o.flowPalace(),
        o.areas().stream()
            .map(
                a ->
                    new Area(
                        a.topic().name(),
                        a.level().wire(),
                        a.level().wordVi(),
                        a.summary(),
                        a.reasons()))
            .toList(),
        o.thaiTue().stream()
            .map(s -> new LuuStar(s.star(), s.nameVi(), s.palace(), s.text().orElse(null)))
            .toList(),
        o.folk()
            .map(
                f ->
                    new Folk(
                        f.intro(),
                        f.items().stream()
                            .map(i -> new FolkItem(i.kind().wire(), i.label(), i.text()))
                            .toList()))
            .orElse(null));
  }
}
