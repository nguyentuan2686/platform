package dev.platform.reading.tuvi.application.year;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import dev.platform.reading.tuvi.application.qa.IdentityPort;
import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.ChartFixture;
import dev.platform.reading.tuvi.domain.DailyFacts;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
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
  private final KnowledgePort knowledge =
      new KnowledgePort() {
        @Override
        public Optional<String> find(KnowledgeKey key, String lang) {
          String v = key.value();
          return v.startsWith("tuvi:frame=")
              ? Optional.ofNullable(frames.get(v.substring("tuvi:frame=".length())))
              : Optional.empty();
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
    service = new YearOverviewService(identity, charts, knowledge, CLOCK);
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
