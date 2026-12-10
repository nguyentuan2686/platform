package dev.platform.reading.tuvi.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.reading.tuvi.application.year.YearOverviewService;
import java.util.List;

/** JSON of {@code GET /tuvi/year/{year}} (schema {@code YearOverview}). */
record YearOverviewResponse(
    int year,
    @JsonProperty("can_chi") String canChi,
    @JsonProperty("flow_palace") String flowPalace,
    List<Area> areas) {

  record Area(
      String topic,
      String level,
      @JsonProperty("level_vi") String levelVi,
      String summary,
      List<String> reasons) {}

  static YearOverviewResponse from(YearOverviewService.Overview o) {
    return new YearOverviewResponse(
        o.year(),
        o.canChi(),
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
            .toList());
  }
}
