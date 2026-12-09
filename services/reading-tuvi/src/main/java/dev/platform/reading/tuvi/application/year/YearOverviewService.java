package dev.platform.reading.tuvi.application.year;

import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.ChartResult;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.application.qa.IdentityPort;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.number.NapAm;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The caller's own year in six areas (spec {@code 2026-12-09-year-overview-design.md}): for each
 * area the {@link YearlyVerdict} Q&A puts on its "KẾT LUẬN NĂM" line, worded by the same frames.
 * Deterministic: no model, nothing charged. Only this year and the next one in Vietnam.
 */
public class YearOverviewService {

  /** The areas, in the order the page shows them. */
  static final List<QaTopic> AREAS =
      List.of(
          QaTopic.VanNam,
          QaTopic.TinhDuyen,
          QaTopic.SuNghiep,
          QaTopic.TaiLoc,
          QaTopic.SucKhoe,
          QaTopic.GiaDao);

  /** At most this many reasons per area, the strongest first. */
  static final int MAX_REASONS = 2;

  private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final String LANG = "vi";

  private final IdentityPort identity;
  private final ChartPort charts;
  private final KnowledgePort knowledge;
  private final Clock clock;

  public YearOverviewService(
      IdentityPort identity, ChartPort charts, KnowledgePort knowledge, Clock clock) {
    this.identity = identity;
    this.charts = charts;
    this.knowledge = knowledge;
    this.clock = clock;
  }

  /** One area: its computed level, the level's line and up to {@value #MAX_REASONS} reasons. */
  public record Area(
      QaTopic topic, YearlyVerdict.Level level, String summary, List<String> reasons) {
    public Area {
      reasons = List.copyOf(reasons);
    }
  }

  /** {@code flowPalace}: the natal palace the year's lưu niên falls in, in Vietnamese. */
  public record Overview(int year, String canChi, String flowPalace, List<Area> areas) {
    public Overview {
      areas = List.copyOf(areas);
    }
  }

  /**
   * @throws QaInvalidRequestException {@code year} for any year but this one and the next
   * @throws QaConflictException {@code no_profile} without a saved chart
   */
  public Overview overview(String bearer, int year) {
    LocalDate today = clock.instant().atZone(VN).toLocalDate();
    if (year != today.getYear() && year != today.getYear() + 1) {
      throw new QaInvalidRequestException("year");
    }
    Birth birth = identity.profile(bearer).orElseThrow(() -> new QaConflictException("no_profile"));
    ChartResult chart = charts.chart(birth);
    // 1 July always lies in that lunar year; this year reads today's layer, as Q&A does
    LocalDate date = year == today.getYear() ? today : LocalDate.of(year, 7, 1);
    FlowLayer layer = charts.daily(birth, date).facts().yearly();
    List<Area> areas = new ArrayList<>();
    for (QaTopic topic : AREAS) {
      YearlyVerdict.Verdict v = YearlyVerdict.of(chart.chart(), topic, year, layer);
      areas.add(new Area(topic, v.level(), summary(topic, v), reasons(v)));
    }
    return new Overview(
        year, NapAm.canChi(year), chart.chart().palace(layer.palaceKey()).nameVi(), areas);
  }

  /** The outcome frame Q&A words the verdict with (situated first), as a sentence. */
  private String summary(QaTopic topic, YearlyVerdict.Verdict v) {
    String generic = "verdict_" + topic.name().toLowerCase(Locale.ROOT) + "_" + v.level().wire();
    Optional<String> situated =
        v.situation().isEmpty() ? Optional.empty() : frame(generic + "_" + v.situation());
    return sentence(
        situated
            .or(() -> frame(generic))
            .orElse(topic.labelVi() + " của con " + v.level().wordVi()));
  }

  /** Each scored fact with its reason frame, as Q&A words it ("fact – frame"); never "none". */
  private List<String> reasons(YearlyVerdict.Verdict v) {
    List<String> out = new ArrayList<>();
    for (YearlyVerdict.Reason r : v.reasons()) {
      if ("none".equals(r.code()) || out.size() == MAX_REASONS) {
        continue;
      }
      String text =
          frame("verdict_reason_" + r.code())
              .map(f -> r.factVi() + " – " + lowerFirst(unasked(f)))
              .orElse(r.factVi());
      out.add(sentence(text));
    }
    return out;
  }

  /** The reason frames speak to a question; nothing was asked here. */
  static String unasked(String frame) {
    return frame.replace("cung con hỏi", "cung này").replace("chuyện con hỏi", "chuyện này");
  }

  private Optional<String> frame(String id) {
    return knowledge.find(new KnowledgeKey("tuvi:frame=" + id), LANG).map(String::strip);
  }

  private static String sentence(String text) {
    String s = text.strip();
    if (s.isEmpty()) {
      return s;
    }
    s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
    return s.endsWith(".") ? s : s + ".";
  }

  private static String lowerFirst(String text) {
    String s = text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
    return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
  }
}
