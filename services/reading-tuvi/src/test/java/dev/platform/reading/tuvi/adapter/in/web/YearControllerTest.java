package dev.platform.reading.tuvi.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.tuvi.ContractSupport;
import dev.platform.reading.tuvi.application.usage.FeatureUseUseCase;
import dev.platform.reading.tuvi.application.year.YearOverviewService;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict;
import dev.platform.starter.web.PlatformWebAutoConfiguration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(YearController.class)
@Import({PlatformWebAutoConfiguration.class, ReadingExceptionHandler.class})
class YearControllerTest {

  static final String TOKEN = "local-test-internal-token";

  @Autowired MockMvc mvc;
  @MockitoBean YearOverviewService service;
  @MockitoBean FeatureUseUseCase featureUse;

  private static MockHttpServletRequestBuilder year(String y) {
    return get("/tuvi/year/" + y)
        .header("X-Internal-Token", TOKEN)
        .header("Authorization", "Bearer sess-1");
  }

  private static YearOverviewService.Overview overview() {
    List<YearOverviewService.Area> areas = new java.util.ArrayList<>();
    areas.add(
        new YearOverviewService.Area(
            QaTopic.VanNam,
            YearlyVerdict.Level.BINH,
            "Vận năm của con ở mức bình.",
            List.of("Lưu niên ở cung Thiên Di – năm này êm.")));
    for (QaTopic t :
        List.of(
            QaTopic.TinhDuyen, QaTopic.SuNghiep, QaTopic.TaiLoc, QaTopic.SucKhoe, QaTopic.GiaDao)) {
      areas.add(new YearOverviewService.Area(t, YearlyVerdict.Level.THUAN, "Thuận.", List.of()));
    }
    return new YearOverviewService.Overview(
        2027, "Đinh Mùi", Optional.of(2026), "Thiên Di", areas, RING, Optional.empty());
  }

  static final List<YearOverviewService.LuuStar> RING =
      List.of(
          new YearOverviewService.LuuStar(
              "ThaiTue", "lưu Thái Tuế", "Tài Bạch", Optional.of("Lưu Thái Tuế đến cung này.")),
          new YearOverviewService.LuuStar("TangMon", "lưu Tang Môn", "Thiên Di", Optional.empty()),
          new YearOverviewService.LuuStar(
              "BachHo", "lưu Bạch Hổ", "Phúc Đức", Optional.of("Bạch Hổ.")),
          new YearOverviewService.LuuStar(
              "DieuKhach", "lưu Điếu Khách", "Quan Lộc", Optional.of("Điếu Khách.")));

  private static YearOverviewService.Overview withFolk() {
    YearOverviewService.Overview o = overview();
    return new YearOverviewService.Overview(
        o.year(),
        o.canChi(),
        Optional.of(2027),
        o.flowPalace(),
        o.areas(),
        o.thaiTue(),
        Optional.of(
            new YearOverviewService.Folk(
                "Theo cách xem tuổi dân gian.",
                List.of(
                    new YearOverviewService.FolkItem(
                        YearOverviewService.FolkKind.THAI_TUE, "Phạm Thái Tuế: hình, phá", "A. B."),
                    new YearOverviewService.FolkItem(
                        YearOverviewService.FolkKind.TAM_TAI, "Tam Tai năm đầu", "C."),
                    new YearOverviewService.FolkItem(
                        YearOverviewService.FolkKind.SAO, "Sao chiếu mệnh: Kế Đô", "D."),
                    new YearOverviewService.FolkItem(
                        YearOverviewService.FolkKind.HAN, "Hạn: Địa Võng", "E.")))));
  }

  private JsonNode okJson(String y) throws Exception {
    String body =
        mvc.perform(year(y))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    return JsonMapper.shared().readTree(body);
  }

  @Test
  void the_overview_matches_the_spec_schema() throws Exception {
    when(service.overview("sess-1", 2027)).thenReturn(overview());

    JsonNode json = okJson("2027");

    assertThat(ContractSupport.componentSchema("YearOverview").validate(json)).isEmpty();
    assertThat(json.get("can_chi").asString()).isEqualTo("Đinh Mùi");
    // asked before Tết: the parts are read for the lunar year before
    assertThat(json.get("lunar_year").asInt()).isEqualTo(2026);
    assertThat(json.get("lunar_can_chi").asString()).isEqualTo("Bính Ngọ");
    assertThat(json.get("areas").get(0).get("level").asString()).isEqualTo("binh");
    assertThat(json.get("areas").get(0).get("level_vi").asString()).isEqualTo("bình");
    assertThat(json.get("areas").get(1).get("topic").asString()).isEqualTo("TinhDuyen");
  }

  @Test
  void the_ring_is_written_and_folk_is_null_while_the_gate_is_closed() throws Exception {
    when(service.overview("sess-1", 2027)).thenReturn(overview());

    JsonNode json = okJson("2027");

    assertThat(json.has("folk")).isTrue();
    assertThat(json.get("folk").isNull()).isTrue();
    JsonNode ring = json.get("thai_tue");
    assertThat(ring).hasSize(4);
    assertThat(ring.get(0).get("star").asString()).isEqualTo("ThaiTue");
    assertThat(ring.get(0).get("name_vi").asString()).isEqualTo("lưu Thái Tuế");
    assertThat(ring.get(0).get("palace").asString()).isEqualTo("Tài Bạch");
    assertThat(ring.get(0).get("text").asString()).isEqualTo("Lưu Thái Tuế đến cung này.");
    // no reading: an explicit null
    assertThat(ring.get(1).has("text")).isTrue();
    assertThat(ring.get(1).get("text").isNull()).isTrue();
  }

  @Test
  void the_folk_part_matches_the_spec_schema_when_on() throws Exception {
    when(service.overview("sess-1", 2028)).thenReturn(withFolk());

    JsonNode json = okJson("2028");

    assertThat(ContractSupport.componentSchema("YearOverview").validate(json)).isEmpty();
    JsonNode folk = json.get("folk");
    assertThat(folk.get("intro").asString()).isEqualTo("Theo cách xem tuổi dân gian.");
    assertThat(folk.get("items")).hasSize(4);
    assertThat(folk.get("items").get(0).get("kind").asString()).isEqualTo("thai_tue");
    assertThat(folk.get("items").get(1).get("kind").asString()).isEqualTo("tam_tai");
    assertThat(folk.get("items").get(1).get("label").asString()).isEqualTo("Tam Tai năm đầu");
    assertThat(folk.get("items").get(3).get("text").asString()).isEqualTo("E.");
  }

  @Test
  void an_overview_from_an_older_chart_svc_has_an_empty_ring() throws Exception {
    YearOverviewService.Overview o = overview();
    when(service.overview("sess-1", 2027))
        .thenReturn(
            new YearOverviewService.Overview(
                o.year(),
                o.canChi(),
                Optional.empty(),
                o.flowPalace(),
                o.areas(),
                List.of(),
                Optional.empty()));

    JsonNode json = okJson("2027");

    assertThat(ContractSupport.componentSchema("YearOverview").validate(json)).isEmpty();
    assertThat(json.get("thai_tue")).isEmpty();
    assertThat(json.has("lunar_year")).isFalse();
    assertThat(json.has("lunar_can_chi")).isFalse();
  }

  @Test
  void no_session_is_401_and_never_reaches_the_service() throws Exception {
    mvc.perform(get("/tuvi/year/2027").header("X-Internal-Token", TOKEN))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(service);
  }

  @Test
  void a_year_that_is_not_four_digits_is_400() throws Exception {
    mvc.perform(year("27")).andExpect(status().isBadRequest());
    mvc.perform(year("abcd")).andExpect(status().isBadRequest());
    verifyNoInteractions(service);
  }

  @Test
  void a_year_out_of_range_is_400_on_field_year() throws Exception {
    when(service.overview("sess-1", 2030)).thenThrow(new QaInvalidRequestException("year"));
    mvc.perform(year("2030"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("year"));
  }

  @Test
  void no_saved_chart_is_409_no_profile() throws Exception {
    when(service.overview("sess-1", 2027)).thenThrow(new QaConflictException("no_profile"));
    mvc.perform(year("2027"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.reason").value("no_profile"));
  }
}
