package dev.platform.reading.tuvi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import dev.platform.reading.core.application.qa.AnswerSource;
import dev.platform.reading.core.application.qa.FreeQuota;
import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaMergeUseCase;
import dev.platform.reading.core.application.qa.QaStatus;
import dev.platform.reading.core.application.qa.admin.AdminItem;
import dev.platform.reading.core.application.qa.admin.AdminKind;
import dev.platform.reading.core.application.qa.admin.AdminPage;
import dev.platform.reading.core.application.qa.admin.AdminSource;
import dev.platform.reading.core.application.qa.admin.AdminStats;
import dev.platform.reading.core.application.qa.admin.AdminThread;
import dev.platform.reading.core.application.qa.admin.QaAdminUseCase;
import dev.platform.reading.core.application.qa.admin.Rating;
import dev.platform.reading.core.application.qa.admin.Review;
import dev.platform.reading.tuvi.adapter.in.web.QaController;
import dev.platform.reading.tuvi.adapter.in.web.QaMergeController;
import dev.platform.reading.tuvi.adapter.in.web.ReadingController;
import dev.platform.reading.tuvi.application.BasicReading;
import dev.platform.reading.tuvi.application.BasicReadingUseCase;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.TodayReading;
import dev.platform.reading.tuvi.application.TodayUseCase;
import dev.platform.reading.tuvi.application.UpstreamUnavailableException;
import dev.platform.reading.tuvi.application.UpstreamValidationException;
import dev.platform.reading.tuvi.application.qa.QaService;
import dev.platform.reading.tuvi.application.qa.ReadingDetail;
import dev.platform.reading.tuvi.application.qa.ReadingSummary;
import dev.platform.reading.tuvi.domain.Area;
import dev.platform.reading.tuvi.domain.Level;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.starter.web.PlatformWebAutoConfiguration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest({
  ReadingController.class,
  QaController.class,
  QaMergeController.class,
  dev.platform.reading.tuvi.adapter.in.web.NumberCheckController.class,
  dev.platform.reading.tuvi.adapter.in.web.YearController.class,
  dev.platform.reading.tuvi.adapter.in.web.QaAdminController.class,
  dev.platform.reading.tuvi.adapter.in.web.AdminDashboardController.class
})
@Import({
  PlatformWebAutoConfiguration.class,
  dev.platform.reading.tuvi.adapter.in.web.ReadingExceptionHandler.class,
  QaSseContractTest.SyncExecutor.class
})
class ContractTest {

  static final String INTERNAL = "local-test-internal-token";
  static final UUID QA_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");

  @MockitoBean QaService qa;
  @MockitoBean QaMergeUseCase qaMerge;
  @MockitoBean QaAdminUseCase qaAdmin;
  @MockitoBean dev.platform.reading.core.application.qa.admin.QaDashboardUseCase qaDashboard;
  @MockitoBean dev.platform.reading.tuvi.application.usage.FeatureUseUseCase featureUse;

  private ResultActions adminCall(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req)
      throws Exception {
    return mvc.perform(req.header("X-Internal-Token", INTERNAL).header("X-Admin-Account", "acc-1"));
  }

  @Test
  void admin_qa_bodies_match_the_spec_schema() throws Exception {
    Instant at = Instant.parse("2026-12-10T03:00:00Z");
    LocalDate day = LocalDate.of(2026, 12, 10);
    Review review = new Review(Rating.BAD, null, at);
    when(qaAdmin.list(any(), any()))
        .thenReturn(
            new AdminPage(
                List.of(
                    new AdminItem(
                        QA_ID,
                        at,
                        "TaiLoc",
                        AdminKind.ADMIN,
                        AdminSource.LLM,
                        "groq",
                        2,
                        "Tài lộc?",
                        Rating.GOOD),
                    new AdminItem(
                        QA_ID,
                        at,
                        "TaiLoc",
                        AdminKind.FREE,
                        AdminSource.REFUSED,
                        null,
                        1,
                        null,
                        null)),
                day.minusDays(6),
                day,
                1,
                20,
                2,
                false,
                new AdminPage.Search(2, 2000, false)));
    when(qaAdmin.thread(any(), any()))
        .thenReturn(
            new AdminThread(
                QA_ID,
                at,
                "TaiLoc",
                AdminKind.PAID,
                AdminSource.LLM,
                "ANSWERED",
                null,
                10,
                List.of(
                    new AdminThread.Turn(0, "Hỏi", "Đáp", AdminSource.LLM, "groq", at, at),
                    new AdminThread.Turn(1, "Thêm", null, null, null, at, null)),
                review));
    when(qaAdmin.review(any(), any(), any(), any())).thenReturn(review);
    var window = new AdminStats.Window(Map.of(AdminSource.LLM, 3), 3, 0.0, 1500L, null);
    when(qaAdmin.stats()).thenReturn(new AdminStats(window, window));

    JsonNode list = JsonMapper.shared().readTree(okBody(adminCall(get("/tuvi/admin/qa?q=x"))));
    JsonNode thread =
        JsonMapper.shared().readTree(okBody(adminCall(get("/tuvi/admin/qa/" + QA_ID))));
    JsonNode stats = JsonMapper.shared().readTree(okBody(adminCall(get("/tuvi/admin/qa/stats"))));
    JsonNode saved =
        JsonMapper.shared()
            .readTree(
                okBody(
                    adminCall(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                                "/tuvi/admin/qa/" + QA_ID + "/review")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"rating\":\"bad\"}"))));

    assertThat(ContractSupport.componentSchema("QaAdminList").validate(list)).isEmpty();
    assertThat(ContractSupport.componentSchema("QaAdminThread").validate(thread)).isEmpty();
    assertThat(ContractSupport.componentSchema("QaAdminStats").validate(stats)).isEmpty();
    assertThat(ContractSupport.componentSchema("QaAdminReview").validate(saved)).isEmpty();
    assertThat(stats.get("today").get("by_source").get("failed").asInt()).isZero();
    JsonNode bad = JsonMapper.shared().readTree("{\"items\":[{}],\"turns\":[{}],\"today\":1}");
    for (String s : List.of("QaAdminList", "QaAdminThread", "QaAdminStats", "QaAdminReview")) {
      assertThat(ContractSupport.componentSchema(s).validate(bad)).as(s).isNotEmpty();
    }
  }

  @Test
  void admin_dashboard_matches_the_spec_schema() throws Exception {
    LocalDate day = LocalDate.of(2026, 12, 11);
    var counts = new dev.platform.starter.stats.DailyCounts(5, Map.of(day, 2L));
    var window = counts.window(day);
    var series = counts.series(day);
    Instant at = Instant.parse("2026-12-11T03:00:00Z");
    when(qaDashboard.dashboard("acc-1"))
        .thenReturn(
            new dev.platform.reading.core.application.qa.admin.QaDashboard(
                window,
                window,
                window,
                new dev.platform.reading.core.application.qa.admin.QaDashboard.Unanswered(
                    1, 0, 0, 0, 2),
                Map.of("paid", 1L, "free", 3L, "admin", 0L),
                List.of(
                    new dev.platform.reading.core.application.qa.admin.QaDashboard.TopicCount(
                        "TaiLoc", 2)),
                new dev.platform.reading.core.application.qa.admin.QaDashboard.Latency(1500, 4000),
                new dev.platform.reading.core.application.qa.admin.QaDashboard.Llm(
                    window,
                    window,
                    List.of(
                        new dev.platform.reading.core.application.qa.admin.QaDashboard
                            .ProviderUsage("cerebras", 3, 100, 50, 0, null),
                        new dev.platform.reading.core.application.qa.admin.QaDashboard
                            .ProviderUsage("groq", 1, 10, 5, 2, at))),
                new dev.platform.reading.core.application.qa.admin.QaDashboard.Series(
                    series, series, series, series),
                List.of(
                    new dev.platform.reading.core.application.qa.admin.QaDashboard.RecentReading(
                        QA_ID, "free", "TaiLoc", "PENDING", at, null))));
    var features =
        new java.util.EnumMap<
            dev.platform.reading.tuvi.application.usage.Feature,
            dev.platform.starter.stats.StatWindow>(
            dev.platform.reading.tuvi.application.usage.Feature.class);
    for (var f : dev.platform.reading.tuvi.application.usage.Feature.values()) {
      features.put(f, window);
    }
    when(featureUse.windows()).thenReturn(features);

    JsonNode body = JsonMapper.shared().readTree(okBody(adminCall(get("/tuvi/admin/dashboard"))));

    assertThat(ContractSupport.componentSchema("AdminDashboard").validate(body)).isEmpty();
    assertThat(body.get("features").get("number_check").get("prev_d30").isNumber()).isTrue();
    assertThat(body.get("series").get("llm_cost_micro_usd").size()).isEqualTo(30);
    assertThat(body.get("recent").get(0).has("first_question")).isFalse();
    JsonNode bad = JsonMapper.shared().readTree("{\"questions\":{\"today\":1}}");
    assertThat(ContractSupport.componentSchema("AdminDashboard").validate(bad)).isNotEmpty();
    var noAdmin =
        mvc.perform(get("/tuvi/admin/dashboard").header("X-Internal-Token", INTERNAL))
            .andReturn()
            .getResponse();
    assertThat(noAdmin.getStatus()).isEqualTo(400);
  }

  @Test
  void admin_qa_list_accepts_only_the_unanswered_status() throws Exception {
    when(qaAdmin.list(any(), any()))
        .thenReturn(
            new AdminPage(
                List.of(),
                LocalDate.of(2026, 12, 5),
                LocalDate.of(2026, 12, 11),
                1,
                20,
                0,
                false,
                null));

    okBody(adminCall(get("/tuvi/admin/qa?status=unanswered")));
    var captor =
        org.mockito.ArgumentCaptor.forClass(
            dev.platform.reading.core.application.qa.admin.AdminFilter.class);
    org.mockito.Mockito.verify(qaAdmin).list(captor.capture(), any());
    assertThat(captor.getValue().unanswered()).isTrue();
    assertThat(
            adminCall(get("/tuvi/admin/qa?status=answered")).andReturn().getResponse().getStatus())
        .isEqualTo(400);
  }

  @MockitoBean dev.platform.reading.tuvi.application.number.NumberCheckService numberCheck;

  @MockitoBean dev.platform.reading.tuvi.application.year.YearOverviewService yearOverview;

  private ResultActions qaGet(String path) throws Exception {
    return mvc.perform(
        get(path).header("X-Internal-Token", INTERNAL).header("Authorization", "Bearer s"));
  }

  @Test
  void qa_list_matches_the_spec_schema() throws Exception {
    when(qa.list("s"))
        .thenReturn(
            List.of(
                new ReadingSummary(
                    QA_ID,
                    QaKind.PAID,
                    QaTopic.TaiLoc,
                    QaStatus.ANSWERED,
                    Instant.parse("2026-11-25T03:00:00Z"),
                    2),
                new ReadingSummary(
                    UUID.randomUUID(),
                    QaKind.FREE,
                    QaTopic.GiaDao,
                    QaStatus.REFUSED,
                    Instant.parse("2026-11-25T02:00:00Z"),
                    0,
                    "Năm sau nhà tôi có nên sửa lại bếp không",
                    true,
                    new dev.platform.reading.tuvi.application.qa.AskedRelative(
                        UUID.randomUUID(), "Minh", "con_trai"))));

    JsonNode json = JsonMapper.shared().readTree(okBody(qaGet("/tuvi/qa/readings")));

    assertThat(ContractSupport.componentSchema("QaReadingList").validate(json)).isEmpty();
    JsonNode first = json.get("readings").get(0);
    assertThat(first.get("reading_id").asString()).isEqualTo(QA_ID.toString());
    // no preview known: the field is left out; refused is always there
    assertThat(first.has("question_preview")).isFalse();
    assertThat(first.get("refused").asBoolean()).isFalse();
    JsonNode second = json.get("readings").get(1);
    assertThat(second.get("question_preview").asString())
        .isEqualTo("Năm sau nhà tôi có nên sửa lại bếp không");
    assertThat(second.get("refused").asBoolean()).isTrue();
    // relatives (Task 7): the person asked about, null for the caller's own
    assertThat(first.get("relative").isNull()).isTrue();
    assertThat(second.get("relative").get("label").asString()).isEqualTo("Minh");
    assertThat(second.get("relative").get("relation").asString()).isEqualTo("con_trai");
  }

  @Test
  void qa_reading_matches_the_spec_schema() throws Exception {
    Instant at = Instant.parse("2026-11-25T03:00:00Z");
    when(qa.get("s", QA_ID))
        .thenReturn(
            new ReadingDetail(
                QA_ID,
                QaKind.PAID,
                QaTopic.TaiLoc,
                QaStatus.RETRYING,
                at,
                at.plusSeconds(86400),
                2,
                "Ta đang ngẫm.",
                "Lời nhắc.",
                List.of(new ReadingDetail.Message(0, "Tài lộc ra sao", null, at)),
                null,
                null));

    JsonNode json = JsonMapper.shared().readTree(okBody(qaGet("/tuvi/qa/readings/" + QA_ID)));

    assertThat(ContractSupport.componentSchema("QaReading").validate(json)).isEmpty();
    assertThat(json.get("messages").get(0).get("answer").isNull()).isTrue();
    assertThat(json.get("relative").isNull()).isTrue();

    when(qa.get("s", QA_ID))
        .thenReturn(
            new ReadingDetail(
                QA_ID,
                QaKind.FREE,
                QaTopic.TaiLoc,
                QaStatus.ANSWERED,
                at,
                null,
                0,
                null,
                "Lời nhắc.",
                List.of(
                    new ReadingDetail.Message(0, "Tài lộc ra sao", "Con à.", at),
                    new ReadingDetail.Message(
                        1, "Thế sức khỏe năm sau thì sao", "Con à.", at, QaTopic.SucKhoe)),
                AnswerSource.LLM,
                new dev.platform.reading.tuvi.application.qa.AskedRelative(
                    UUID.randomUUID(), "Lan", "me")));
    JsonNode answered = JsonMapper.shared().readTree(okBody(qaGet("/tuvi/qa/readings/" + QA_ID)));
    assertThat(ContractSupport.componentSchema("QaReading").validate(answered)).isEmpty();
    // a message without its own topic carries the reading's; a moved follow-up its own
    assertThat(answered.get("messages").get(0).get("topic").asString()).isEqualTo("TaiLoc");
    assertThat(answered.get("messages").get(1).get("topic").asString()).isEqualTo("SucKhoe");
    assertThat(answered.get("relative").get("label").asString()).isEqualTo("Lan");
    assertThat(answered.get("relative").get("relation").asString()).isEqualTo("me");
  }

  @Test
  void qa_free_quota_and_conflict_match_the_spec_schema() throws Exception {
    when(qa.freeQuota("s")).thenReturn(new FreeQuota(3, 3, 0));

    JsonNode json = JsonMapper.shared().readTree(okBody(qaGet("/tuvi/qa/free-quota")));

    assertThat(ContractSupport.componentSchema("QaFreeQuota").validate(json)).isEmpty();

    when(qa.list("s")).thenThrow(new QaConflictException("reading_in_progress"));
    JsonNode problem = problem(qaGet("/tuvi/qa/readings"), 409);
    assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    assertThat(problem.get("reason").asString()).isEqualTo("reading_in_progress");
  }

  @Test
  void qa_merge_matches_the_spec_schema() throws Exception {
    UUID guest = UUID.randomUUID();
    UUID account = UUID.randomUUID();
    when(qaMerge.merge(guest, account)).thenReturn(2);
    String body = "{\"guest_id\":\"" + guest + "\",\"account_id\":\"" + account + "\"}";

    JsonNode json =
        JsonMapper.shared()
            .readTree(
                okBody(
                    mvc.perform(
                        post("/internal/qa/merge")
                            .header("X-Internal-Token", INTERNAL)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))));

    assertThat(ContractSupport.componentSchema("MergeResult").validate(json)).isEmpty();
    assertThat(json.get("moved").asInt()).isEqualTo(2);
    assertThat(
            ContractSupport.componentSchema("MergeRequest")
                .validate(JsonMapper.shared().readTree(body)))
        .isEmpty();
    JsonNode bad =
        problem(
            mvc.perform(
                post("/internal/qa/merge")
                    .header("X-Internal-Token", INTERNAL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"guest_id\":\"x\",\"account_id\":\"" + account + "\"}")),
            400);
    assertThat(ContractSupport.componentSchema("Problem").validate(bad)).isEmpty();
    assertThat(bad.get("errors").get(0).get("field").asString()).isEqualTo("guest_id");
  }

  @Test
  void qa_schemas_are_not_vacuous() {
    JsonNode bad = JsonMapper.shared().readTree("{\"readings\":[{}],\"limit\":-1}");
    for (String s : List.of("QaReadingList", "QaReading", "QaFreeQuota", "QaAskRequest")) {
      assertThat(ContractSupport.componentSchema(s).validate(bad)).as(s).isNotEmpty();
    }
    JsonNode ask =
        JsonMapper.shared()
            .readTree(
                "{\"reading_id\":\""
                    + QA_ID
                    + "\",\"kind\":\"PAID\",\"topic\":\"TaiLoc\",\"question\":\"Tài lộc?\","
                    + "\"lang\":\"vi\"}");
    assertThat(ContractSupport.componentSchema("QaAskRequest").validate(ask)).isEmpty();
    JsonNode relative =
        JsonMapper.shared()
            .readTree(
                "{\"reading_id\":\""
                    + QA_ID
                    + "\",\"kind\":\"PAID\",\"topic\":\"TaiLoc\",\"question\":\"Tài lộc?\","
                    + "\"lang\":\"vi\",\"relative_id\":\""
                    + QA_ID
                    + "\",\"relative_mode\":\"auto\",\"as_self\":false}");
    assertThat(ContractSupport.componentSchema("QaAskRequest").validate(relative)).isEmpty();
    JsonNode badMode =
        JsonMapper.shared().readTree(relative.toString().replace("\"auto\"", "\"always\""));
    assertThat(ContractSupport.componentSchema("QaAskRequest").validate(badMode)).isNotEmpty();
  }

  private static String okBody(ResultActions result) throws Exception {
    var response = result.andReturn().getResponse();
    assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
    return response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
  }

  static final String BODY =
      "{\"birth\":\"1994-03-12T08:30\",\"zone\":\"Asia/Ho_Chi_Minh\",\"gender\":\"male\","
          + "\"calendar\":\"VN\"%s}";

  @Autowired MockMvc mvc;
  @Autowired RequestMappingHandlerMapping mappings;
  @MockitoBean BasicReadingUseCase basic;
  @MockitoBean TodayUseCase today;

  @Test
  void every_path_and_method_in_the_spec_is_served() {
    Set<String> served = new HashSet<>();
    for (Map.Entry<RequestMappingInfo, ?> e : mappings.getHandlerMethods().entrySet()) {
      for (RequestMethod m : e.getKey().getMethodsCondition().getMethods()) {
        e.getKey().getPatternValues().forEach(p -> served.add(m + " " + p));
      }
    }
    Set<String> declared = new HashSet<>();
    JsonNode paths = ContractSupport.openApi().get("paths");
    for (String path : paths.propertyNames()) {
      for (String method : paths.get(path).propertyNames()) {
        declared.add(method.toUpperCase(Locale.ROOT) + " " + path);
      }
    }

    assertThat(declared)
        .containsExactlyInAnyOrder(
            "POST /tuvi/readings/basic",
            "POST /tuvi/readings/today",
            "POST /tuvi/qa/readings",
            "GET /tuvi/qa/readings",
            "DELETE /tuvi/qa/readings",
            "GET /tuvi/qa/readings/{id}",
            "POST /tuvi/qa/readings/{id}/follow-ups",
            "GET /tuvi/qa/free-quota",
            "POST /internal/qa/merge",
            "POST /tuvi/number-check",
            "GET /tuvi/number-check/quota",
            "GET /tuvi/year/{year}",
            "GET /tuvi/admin/qa",
            "GET /tuvi/admin/qa/stats",
            "GET /tuvi/admin/qa/{id}",
            "PUT /tuvi/admin/qa/{id}/review",
            "GET /tuvi/admin/dashboard");
    assertThat(served).containsAll(declared);
  }

  @Test
  void basic_response_matches_the_spec_schema() throws Exception {
    List<BasicReading.RenderedSection> sections =
        IntStream.range(0, 17)
            .mapToObj(
                i ->
                    new BasicReading.RenderedSection(
                        "s" + i, i % 2 == 0 ? null : "Tiêu đề", List.of("dòng")))
            .toList();
    when(basic.basic(any(Birth.class)))
        .thenReturn(new BasicReading("LaoThienCo", "iztro-default", "a".repeat(64), 1, sections));

    JsonNode json = ok(basicRequest());

    assertThat(ContractSupport.componentSchema("BasicReading").validate(json)).isEmpty();
  }

  @Test
  void today_response_matches_the_spec_schema() throws Exception {
    List<TodayReading.AreaLine> areas =
        List.of(
            new TodayReading.AreaLine(Area.CongViec, "Công việc", Level.Thuan, "a"),
            new TodayReading.AreaLine(Area.DiLai, "Đi lại", Level.Binh, "b"),
            new TodayReading.AreaLine(Area.TienBac, "Tiền bạc", Level.LuuY, "c"),
            new TodayReading.AreaLine(Area.SucKhoe, "Sức khỏe", Level.Binh, "d"));
    when(today.today(any(Birth.class), any(LocalDate.class)))
        .thenReturn(
            new TodayReading(
                LocalDate.of(2026, 11, 24), "15/10", "Giáp Tý", "LaoThienCo", "o", areas, "c"));

    JsonNode json =
        ok(
            post("/tuvi/readings/today")
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY.formatted(",\"date\":\"2026-11-24\"")));

    assertThat(ContractSupport.componentSchema("TodayReading").validate(json)).isEmpty();
  }

  @Test
  void schema_checks_are_not_vacuous() {
    JsonNode bad = JsonMapper.shared().readTree("{\"character\":\"X\",\"sections\":[]}");
    assertThat(ContractSupport.componentSchema("BasicReading").validate(bad)).isNotEmpty();
    assertThat(ContractSupport.componentSchema("TodayReading").validate(bad)).isNotEmpty();
    JsonNode noType = JsonMapper.shared().readTree("{\"title\":\"x\",\"status\":503}");
    assertThat(ContractSupport.componentSchema("Problem").validate(noType)).isNotEmpty();
  }

  @Test
  void malformed_body_problem_matches_the_spec_schema() throws Exception {
    JsonNode problem =
        problem(
            mvc.perform(
                post("/tuvi/readings/basic")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{nope")),
            400);

    assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    assertThat(problem.get("errors").get(0).get("field").asString()).isEqualTo("body");
  }

  @Test
  void upstream_rejection_problem_matches_the_spec_schema() throws Exception {
    when(basic.basic(any(Birth.class)))
        .thenThrow(
            new UpstreamValidationException(
                List.of(new UpstreamValidationException.FieldError("birth", "invalid"))));

    JsonNode problem = problem(mvc.perform(basicRequest()), 400);

    assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    assertThat(problem.get("type").asString()).isEqualTo("urn:problem:validation-error");
  }

  @Test
  void unavailable_problem_matches_the_spec_schema() throws Exception {
    when(basic.basic(any(Birth.class))).thenThrow(new UpstreamUnavailableException("x"));

    JsonNode problem = problem(mvc.perform(basicRequest()), 503);

    assertThat(ContractSupport.componentSchema("Problem").validate(problem)).isEmpty();
    assertThat(problem.get("type").asString()).isEqualTo("urn:problem:upstream-unavailable");
  }

  private static String basic() {
    return "/tuvi/readings/basic";
  }

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
      basicRequest() {
    return post(basic()).contentType(MediaType.APPLICATION_JSON).content(BODY.formatted(""));
  }

  private JsonNode ok(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b)
      throws Exception {
    var response = mvc.perform(b).andReturn().getResponse();
    assertThat(response.getStatus()).isEqualTo(200);
    return JsonMapper.shared().readTree(response.getContentAsString());
  }

  private static JsonNode problem(ResultActions result, int status) throws Exception {
    var response = result.andReturn().getResponse();
    assertThat(response.getStatus()).isEqualTo(status);
    assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    return JsonMapper.shared().readTree(response.getContentAsString());
  }
}
