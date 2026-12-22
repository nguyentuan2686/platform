package dev.platform.reading.tuvi.application.year;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.ChartResult;
import dev.platform.reading.tuvi.application.DailyResult;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.application.folk.FolkTexts;
import dev.platform.reading.tuvi.application.qa.IdentityPort;
import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.DailyFacts;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.folk.BatHan;
import dev.platform.reading.tuvi.domain.folk.CuuDieu;
import dev.platform.reading.tuvi.domain.folk.HoangOc;
import dev.platform.reading.tuvi.domain.folk.KimLau;
import dev.platform.reading.tuvi.domain.folk.TamTai;
import dev.platform.reading.tuvi.domain.folk.ThaiTueRelation;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class YearOverviewServiceTest {

  private static final Birth BIRTH =
      new Birth("1994-03-15T10:30:00", "Asia/Ho_Chi_Minh", "female", "VN");
  // 2026-12-09 in Vietnam: this year 2026, next year 2027
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-09T03:00:00Z"), ZoneOffset.UTC);

  private final Chart chart = ChartFixture.load();
  private final FlowLayer layer =
      ChartFixture.layer(
          "QuanLoc",
          new FlowLayer.Mutagen("TaiYin", "Loc"),
          new FlowLayer.Mutagen("TianTong", "Quyen"),
          new FlowLayer.Mutagen("TianJi", "Khoa"),
          new FlowLayer.Mutagen("JuMen", "Ky"));
  private final IdentityPort identity = mock(IdentityPort.class);
  private final ChartPort charts = mock(ChartPort.class);
  private final Map<String, String> frames = new HashMap<>();

  /** Other records by full key ({@code tuvi:luu=*}, {@code tuvi:folk=*}); empty: gate closed. */
  private final Map<String, String> passages = new HashMap<>();

  private final KnowledgePort knowledge =
      new KnowledgePort() {
        @Override
        public Optional<String> find(KnowledgeKey key, String lang) {
          String v = key.value();
          return v.startsWith("tuvi:frame=")
              ? Optional.ofNullable(frames.get(v.substring("tuvi:frame=".length())))
              : Optional.ofNullable(passages.get(v));
        }

        @Override
        public long version() {
          return 1;
        }
      };
  private YearOverviewService service;

  @BeforeEach
  void setUp() {
    when(identity.profile("tok")).thenReturn(Optional.of(BIRTH));
    when(charts.chart(BIRTH)).thenReturn(new ChartResult(chart, "hash", "school"));
    when(charts.daily(any(), any()))
        .thenReturn(new DailyResult(new DailyFacts(layer, layer, layer), "1/1", "Giáp Tý"));
    for (QaTopic t : QaTopic.values()) {
      for (YearlyVerdict.Level l : YearlyVerdict.Level.values()) {
        String key = "verdict_" + t.name().toLowerCase(java.util.Locale.ROOT) + "_" + l.wire();
        frames.put(key, t.name() + " của con " + l.wordVi() + ", câu chữ.");
      }
    }
    for (String code : YearlyVerdict.REASON_CODES) {
      frames.put("verdict_reason_" + code, "Lý do " + code + " ở cung con hỏi, chuyện con hỏi.");
    }
    service = new YearOverviewService(identity, charts, knowledge, new FolkTexts(knowledge), CLOCK);
  }

  // ------------------------------------------------------------- age omens (Task 6)

  private static final Birth MALE_1994 =
      new Birth("1994-03-15T10:30:00", "Asia/Ho_Chi_Minh", "male", "VN");
  private static final String[] BRANCH = {
    "Zi", "Chou", "Yin", "Mao", "Chen", "Si", "Wu", "Wei", "Shen", "You", "Xu", "Hai"
  };

  /** 2027-03-01 in Vietnam (after Tết Đinh Mùi): this year 2027, next year 2028. */
  private YearOverviewService at(String instant, Birth birth) {
    when(identity.profile("tok")).thenReturn(Optional.of(birth));
    when(charts.chart(birth)).thenReturn(new ChartResult(chart, "hash", "school"));
    // doAnswer: re-stubbing with when(...) would call an earlier answer with null arguments
    doAnswer(
            inv -> {
              FlowLayer y = ringLayer(inv.getArgument(1));
              return new DailyResult(new DailyFacts(y, layer, layer), "1/1", "Giáp Tý");
            })
        .when(charts)
        .daily(any(), any());
    return new YearOverviewService(
        identity,
        charts,
        knowledge,
        new FolkTexts(knowledge),
        Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
  }

  /** The yearly layer chart-svc gives for a date: before 7 Feb still the previous lunar year. */
  private FlowLayer ringLayer(LocalDate date) {
    int lunar =
        date.isBefore(LocalDate.of(date.getYear(), 2, 7)) ? date.getYear() - 1 : date.getYear();
    int y = Math.floorMod(lunar - 4, 12);
    return new FlowLayer(
        palaceOn(y),
        BRANCH[y],
        "Jia",
        List.of(),
        List.of(
            new FlowLayer.FlowStar("HongLoan", palaceOn(y + 1)),
            new FlowLayer.FlowStar("ThaiTue", palaceOn(y)),
            new FlowLayer.FlowStar("TangMon", palaceOn(y + 2)),
            new FlowLayer.FlowStar("BachHo", palaceOn(y + 8)),
            new FlowLayer.FlowStar("DieuKhach", palaceOn(y + 10))));
  }

  private String palaceOn(int branch) {
    String key = BRANCH[Math.floorMod(branch, 12)];
    return chart.palaces().stream()
        .filter(p -> p.branch().equals(key))
        .map(Palace::key)
        .findFirst()
        .orElseThrow();
  }

  private String nameOn(int branch) {
    return chart.palace(palaceOn(branch)).nameVi();
  }

  private void openGate() {
    passages.put(KnowledgeKey.folkIntro().value(), " DG-INTRO. ");
    for (ThaiTueRelation r : ThaiTueRelation.values()) {
      passages.put(KnowledgeKey.folk(r).value(), "DG-THÁI-TUẾ-" + r.key() + ".");
    }
    for (TamTai.Position p : TamTai.Position.values()) {
      passages.put(KnowledgeKey.folk(p).value(), "DG-TAM-TAI-" + p.key() + ".");
    }
    for (CuuDieu s : CuuDieu.values()) {
      passages.put(KnowledgeKey.folk(s).value(), "DG-SAO-" + s.key() + ".");
    }
    for (BatHan h : BatHan.values()) {
      passages.put(KnowledgeKey.folk(h).value(), "DG-HẠN-" + h.key() + ".");
    }
    for (KimLau k : KimLau.values()) {
      passages.put(KnowledgeKey.folk(k).value(), "DG-KIM-LÂU.");
    }
    for (HoangOc h : HoangOc.values()) {
      passages.put(KnowledgeKey.folk(h).value(), "DG-HOANG-ỐC.");
    }
  }

  private static List<String> labels(YearOverviewService.Overview o) {
    return o.folk().orElseThrow().items().stream()
        .map(YearOverviewService.FolkItem::label)
        .toList();
  }

  @Test
  void the_thai_tue_ring_of_2027_in_ring_order_with_its_readings() {
    passages.put(KnowledgeKey.luu("ThaiTue").value(), "LƯU-THÁI-TUẾ. ");
    passages.put(KnowledgeKey.luu("TangMon").value(), "LƯU-TANG-MÔN.");
    passages.put(KnowledgeKey.luu("BachHo").value(), "LƯU-BẠCH-HỔ.");

    YearOverviewService.Overview o = at("2027-03-01T03:00:00Z", MALE_1994).overview("tok", 2027);

    // 2027 Mùi (7): Thái Tuế Mùi, Tang Môn Dậu, Bạch Hổ Mão, Điếu Khách Tỵ
    assertThat(o.thaiTue())
        .containsExactly(
            new YearOverviewService.LuuStar(
                "ThaiTue", "lưu Thái Tuế", nameOn(7), Optional.of("LƯU-THÁI-TUẾ.")),
            new YearOverviewService.LuuStar(
                "TangMon", "lưu Tang Môn", nameOn(9), Optional.of("LƯU-TANG-MÔN.")),
            new YearOverviewService.LuuStar(
                "BachHo", "lưu Bạch Hổ", nameOn(3), Optional.of("LƯU-BẠCH-HỔ.")),
            new YearOverviewService.LuuStar(
                "DieuKhach", "lưu Điếu Khách", nameOn(5), Optional.empty()));
  }

  @Test
  void folk_omens_of_2027_for_a_man_born_lunar_1994() {
    openGate();

    YearOverviewService.Overview o = at("2027-03-01T03:00:00Z", MALE_1994).overview("tok", 2027);

    YearOverviewService.Folk folk = o.folk().orElseThrow();
    assertThat(folk.intro()).isEqualTo("DG-INTRO.");
    // tuổi Tuất gặp năm Mùi: hình, phá; tuổi mụ 34 nam: Kế Đô, Địa Võng; no Tam Tai, no Kim Lâu
    assertThat(folk.items())
        .containsExactly(
            new YearOverviewService.FolkItem(
                YearOverviewService.FolkKind.THAI_TUE,
                "Phạm Thái Tuế: hình, phá",
                "DG-THÁI-TUẾ-Hinh. DG-THÁI-TUẾ-Pha."),
            new YearOverviewService.FolkItem(
                YearOverviewService.FolkKind.SAO, "Sao chiếu mệnh: Kế Đô", "DG-SAO-KeDo."),
            new YearOverviewService.FolkItem(
                YearOverviewService.FolkKind.HAN, "Hạn: Địa Võng", "DG-HẠN-DiaVong."));
  }

  @Test
  void the_year_2028_adds_the_first_tam_tai_year() {
    openGate();

    YearOverviewService.Overview o = at("2027-03-01T03:00:00Z", MALE_1994).overview("tok", 2028);

    // tuổi Tuất gặp năm Thân: no Thái Tuế relation; tuổi mụ 35 nam: Thái Âm, Diêm Vương
    assertThat(labels(o))
        .containsExactly("Tam Tai năm đầu", "Sao chiếu mệnh: Thái Âm", "Hạn: Diêm Vương");
    assertThat(o.folk().orElseThrow().items().getFirst().kind())
        .isEqualTo(YearOverviewService.FolkKind.TAM_TAI);
    assertThat(o.thaiTue().getFirst().palace()).isEqualTo(nameOn(8));
  }

  @Test
  void a_woman_gets_the_female_star() {
    openGate();
    Birth female = new Birth("1994-03-15T10:30:00", "Asia/Ho_Chi_Minh", "female", "VN");

    YearOverviewService.Overview o = at("2027-03-01T03:00:00Z", female).overview("tok", 2027);

    // tuổi mụ 34 nữ: Thái Dương (not the male Kế Đô), Địa Võng
    assertThat(labels(o))
        .containsExactly("Phạm Thái Tuế: hình, phá", "Sao chiếu mệnh: Thái Dương", "Hạn: Địa Võng");
  }

  @Test
  void before_tet_this_year_reads_the_previous_lunar_year() {
    openGate();

    // 2027-01-20 is before Tết Đinh Mùi: today's layer is Ngọ, so the viewed year is 2026
    YearOverviewService.Overview o = at("2027-01-20T03:00:00Z", MALE_1994).overview("tok", 2027);

    assertThat(o.lunarYear()).contains(2026);
    // tuổi Tuất gặp năm Ngọ: no relation, no Tam Tai; tuổi mụ 33 nam: Vân Hớn, Thiên La
    assertThat(labels(o)).containsExactly("Sao chiếu mệnh: Vân Hớn", "Hạn: Thiên La");
    assertThat(o.thaiTue().getFirst().palace()).isEqualTo(nameOn(6));
  }

  @Test
  void with_the_gate_closed_there_is_no_folk_part() {
    YearOverviewService.Overview o = at("2027-03-01T03:00:00Z", MALE_1994).overview("tok", 2028);

    assertThat(o.folk()).isEmpty();
    assertThat(o.thaiTue()).hasSize(4);
    // the ring is not gated, so neither is the year it stands for
    assertThat(o.lunarYear()).contains(2028);
  }

  @Test
  void an_omen_without_its_wording_is_left_out() {
    openGate();
    passages.remove(KnowledgeKey.folk(CuuDieu.KE_DO).value());
    passages.remove(KnowledgeKey.folk(ThaiTueRelation.HINH).value());

    YearOverviewService.Overview o = at("2027-03-01T03:00:00Z", MALE_1994).overview("tok", 2027);

    assertThat(o.folk().orElseThrow().items())
        .extracting(YearOverviewService.FolkItem::label, YearOverviewService.FolkItem::text)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("Phạm Thái Tuế: hình, phá", "DG-THÁI-TUẾ-Pha."),
            org.assertj.core.groups.Tuple.tuple("Hạn: Địa Võng", "DG-HẠN-DiaVong."));

    passages.remove(KnowledgeKey.folk(ThaiTueRelation.PHA).value());
    assertThat(labels(at("2027-03-01T03:00:00Z", MALE_1994).overview("tok", 2027)))
        .containsExactly("Hạn: Địa Võng");
  }

  @Test
  void an_older_chart_svc_without_the_ring_gives_no_thai_tue() {
    openGate();
    when(identity.profile("tok")).thenReturn(Optional.of(MALE_1994));
    when(charts.chart(MALE_1994)).thenReturn(new ChartResult(chart, "hash", "school"));
    FlowLayer old = new FlowLayer(palaceOn(7), "Wei", "Ding", List.of());
    when(charts.daily(any(), any()))
        .thenReturn(new DailyResult(new DailyFacts(old, layer, layer), "1/1", "Giáp Tý"));
    YearOverviewService s =
        new YearOverviewService(
            identity,
            charts,
            knowledge,
            new FolkTexts(knowledge),
            Clock.fixed(Instant.parse("2027-03-01T03:00:00Z"), ZoneOffset.UTC));

    YearOverviewService.Overview o = s.overview("tok", 2027);

    assertThat(o.thaiTue()).isEmpty();
    // the folk part needs only the layer's branch
    assertThat(o.folk()).isPresent();
  }

  @Test
  void a_layer_of_neither_year_gives_no_folk_part_rather_than_a_guess() {
    openGate();
    // the default layer is on Tý: neither 2027 (Mùi) nor 2026 (Ngọ)
    YearOverviewService s =
        new YearOverviewService(
            identity,
            charts,
            knowledge,
            new FolkTexts(knowledge),
            Clock.fixed(Instant.parse("2027-03-01T03:00:00Z"), ZoneOffset.UTC));

    YearOverviewService.Overview o = s.overview("tok", 2027);

    assertThat(o.folk()).isEmpty();
    assertThat(o.lunarYear()).isEmpty();
    assertThat(o.areas()).hasSize(6);
  }

  @Test
  void a_birth_after_the_viewed_year_gives_no_folk_part() {
    openGate();
    Chart later =
        new Chart(
            chart.cucNameVi(),
            chart.thanPalace(),
            chart.tuan(),
            chart.triet(),
            chart.palaces(),
            2030);
    YearOverviewService s = at("2027-03-01T03:00:00Z", MALE_1994);
    when(charts.chart(MALE_1994)).thenReturn(new ChartResult(later, "hash", "school"));

    assertThat(s.overview("tok", 2027).folk()).isEmpty();
  }

  @Test
  void six_areas_in_order_with_the_qa_verdict_of_that_year() {
    YearOverviewService.Overview o = service.overview("tok", 2027);

    assertThat(o.year()).isEqualTo(2027);
    assertThat(o.canChi()).isEqualTo("Đinh Mùi");
    assertThat(o.flowPalace()).isEqualTo(chart.palace("QuanLoc").nameVi());
    assertThat(o.areas())
        .extracting(YearOverviewService.Area::topic)
        .containsExactly(
            QaTopic.VanNam,
            QaTopic.TinhDuyen,
            QaTopic.SuNghiep,
            QaTopic.TaiLoc,
            QaTopic.SucKhoe,
            QaTopic.GiaDao);
    for (YearOverviewService.Area a : o.areas()) {
      YearlyVerdict.Verdict v = YearlyVerdict.of(chart, a.topic(), 2027, layer);
      assertThat(a.level()).as(a.topic().name()).isEqualTo(v.level());
      // the frame as a sentence: first letter upper case, one full stop
      assertThat(a.summary())
          .startsWith(a.topic().name())
          .contains(v.level().wordVi())
          .endsWith(".");
      assertThat(a.reasons()).hasSizeLessThanOrEqualTo(2);
      for (String r : a.reasons()) {
        assertThat(r).doesNotContain("con hỏi").endsWith(".");
        assertThat(Character.isUpperCase(r.charAt(0))).as(r).isTrue();
      }
    }
    // 1 July of a later year: always inside that lunar year
    verify(charts).daily(BIRTH, LocalDate.of(2027, 7, 1));
  }

  @Test
  void this_year_reads_today() {
    service.overview("tok", 2026);
    verify(charts).daily(BIRTH, LocalDate.of(2026, 12, 9));
  }

  @Test
  void a_reason_names_its_fact_then_the_frame_and_none_is_left_out() {
    for (YearOverviewService.Area a : service.overview("tok", 2027).areas()) {
      List<YearlyVerdict.Reason> scored =
          YearlyVerdict.of(chart, a.topic(), 2027, layer).reasons().stream()
              .filter(r -> !"none".equals(r.code()))
              .limit(2)
              .toList();
      assertThat(a.reasons()).hasSameSizeAs(scored);
      for (int i = 0; i < scored.size(); i++) {
        assertThat(a.reasons().get(i))
            .containsIgnoringCase(scored.get(i).factVi())
            .contains("lý do " + scored.get(i).code() + " ở cung này, chuyện này");
      }
    }
  }

  @Test
  void without_a_frame_the_level_word_still_says_the_verdict() {
    frames.clear();
    for (YearOverviewService.Area a : service.overview("tok", 2027).areas()) {
      assertThat(a.summary()).contains(a.level().wordVi()).endsWith(".");
    }
  }

  @Test
  void only_this_year_and_the_next_one() {
    for (int y : new int[] {2025, 2028, 1990}) {
      assertThatThrownBy(() -> service.overview("tok", y))
          .isInstanceOf(QaInvalidRequestException.class);
    }
    verify(identity, never()).profile(any());
  }

  @Test
  void no_saved_chart_is_a_no_profile_conflict() {
    when(identity.profile("tok")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.overview("tok", 2027))
        .isInstanceOf(QaConflictException.class)
        .hasMessageContaining("no_profile");
    verify(charts, never()).chart(any());
  }
}
