package dev.platform.reading.tuvi.application.year;

import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.ChartResult;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.application.folk.FolkTexts;
import dev.platform.reading.tuvi.application.qa.IdentityPort;
import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.folk.FolkAgeOmens;
import dev.platform.reading.tuvi.domain.folk.ThaiTueRelation;
import dev.platform.reading.tuvi.domain.number.Gender;
import dev.platform.reading.tuvi.domain.number.NapAm;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.ThaiTueLines;
import dev.platform.reading.tuvi.domain.qa.YearlyVerdict;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The caller's own year in six areas (spec {@code 2026-12-09-year-overview-design.md}): for each
 * area the {@link YearlyVerdict} Q&A puts on its "KẾT LUẬN NĂM" line, worded by the same frames.
 * Deterministic: no model, nothing charged. Only this year and the next one in Vietnam.
 *
 * <p>It also gives the book's lưu Thái Tuế ring of the year and, only while the folk part is on
 * ({@link FolkTexts#enabled()}), the folk age omens (spec {@code 2026-12-20-age-omens-design.md}).
 * The omens are read for the lunar year the layer stands for, from the chart's lunar birth year;
 * neither the age nor the birth year is returned or logged.
 */
public class YearOverviewService {

  private static final Logger LOG = LoggerFactory.getLogger(YearOverviewService.class);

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

  /** Short words of the relations in the "Phạm Thái Tuế: ..." label. */
  private static final Map<ThaiTueRelation, String> RELATION_SHORT =
      Map.of(
          ThaiTueRelation.TRUC, "năm tuổi",
          ThaiTueRelation.XUNG, "xung",
          ThaiTueRelation.HINH, "hình",
          ThaiTueRelation.HAI, "hại",
          ThaiTueRelation.PHA, "phá");

  private final IdentityPort identity;
  private final ChartPort charts;
  private final KnowledgePort knowledge;
  private final FolkTexts folk;
  private final Clock clock;

  public YearOverviewService(
      IdentityPort identity,
      ChartPort charts,
      KnowledgePort knowledge,
      FolkTexts folk,
      Clock clock) {
    this.identity = identity;
    this.charts = charts;
    this.knowledge = knowledge;
    this.folk = folk;
    this.clock = clock;
  }

  /** One area: its computed level, the level's line and up to {@value #MAX_REASONS} reasons. */
  public record Area(
      QaTopic topic, YearlyVerdict.Level level, String summary, List<String> reasons) {
    public Area {
      reasons = List.copyOf(reasons);
    }
  }

  /**
   * A star of the book's lưu Thái Tuế ring: its key ({@code ThaiTue, TangMon, BachHo, DieuKhach}),
   * Vietnamese name ("lưu Thái Tuế"), the natal palace it falls in, and its {@code tuvi:luu=*}
   * reading, empty when the knowledge base serves none.
   */
  public record LuuStar(String star, String nameVi, String palace, Optional<String> text) {}

  /** What a folk item is about, in the order the items come. */
  public enum FolkKind {
    THAI_TUE("thai_tue"),
    TAM_TAI("tam_tai"),
    SAO("sao"),
    HAN("han");

    private final String wire;

    FolkKind(String wire) {
      this.wire = wire;
    }

    public String wire() {
      return wire;
    }
  }

  /** One folk omen, e.g. "Tam Tai năm đầu", with its {@code tuvi:folk=*} wording. */
  public record FolkItem(FolkKind kind, String label, String text) {}

  /** The folk age omens of the year: the intro and the items (no Kim Lâu, no Hoang Ốc). */
  public record Folk(String intro, List<FolkItem> items) {
    public Folk {
      items = List.copyOf(items);
    }
  }

  /**
   * {@code lunarYear}: the lunar year the layer, so every part below, stands for: the year before
   * {@code year} when asked before Tết, else {@code year}; empty when the layer fits neither.
   * {@code flowPalace}: the natal palace the year's lưu niên falls in, in Vietnamese. {@code
   * thaiTue}: the ring in ring order, empty from an older chart-svc. {@code folk}: empty while the
   * folk part is off.
   */
  public record Overview(
      int year,
      String canChi,
      Optional<Integer> lunarYear,
      String flowPalace,
      List<Area> areas,
      List<LuuStar> thaiTue,
      Optional<Folk> folk) {
    public Overview {
      areas = List.copyOf(areas);
      thaiTue = List.copyOf(thaiTue);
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
    Optional<Integer> lunarYear = lunarYear(year, layer);
    return new Overview(
        year,
        NapAm.canChi(year),
        lunarYear,
        chart.chart().palace(layer.palaceKey()).nameVi(),
        areas,
        thaiTue(chart.chart(), layer),
        folk.enabled() ? lunarYear.flatMap(y -> folk(chart.chart(), birth, y)) : Optional.empty());
  }

  /** The ring the layer carries, as the THÁI TUẾ NĂM line reads it; empty without lưu Thái Tuế. */
  private List<LuuStar> thaiTue(Chart chart, FlowLayer layer) {
    List<ThaiTueLines.Placed> ring = ThaiTueLines.placed(layer);
    if (ring.isEmpty() || !ring.getFirst().star().equals("ThaiTue")) {
      return List.of();
    }
    return ring.stream()
        .map(
            p ->
                new LuuStar(
                    p.star(),
                    "lưu " + p.starVi(),
                    chart.palace(p.palaceKey()).nameVi(),
                    knowledge.find(KnowledgeKey.luu(p.star()), LANG).map(String::strip)))
        .toList();
  }

  /** The lunar year the layer stands for (before Tết this year is still the previous one). */
  private static Optional<Integer> lunarYear(int year, FlowLayer layer) {
    try {
      return Optional.of(FolkAgeOmens.viewLunarYear(year, layer.branch()));
    } catch (IllegalArgumentException e) {
      // a layer whose branch is neither the year's nor the one before breaks the chart-svc
      // contract: no folk part rather than one for a guessed year
      LOG.warn("year overview without lunar year year={} reason=layer_branch", year);
      return Optional.empty();
    }
  }

  /** The folk omens for lunar year {@code view}, each item only with its wording. */
  private Optional<Folk> folk(Chart chart, Birth birth, int view) {
    Gender gender = "female".equals(birth.gender()) ? Gender.FEMALE : Gender.MALE;
    return FolkAgeOmens.of(chart.lunarBirthYear(), gender, view)
        .map(o -> new Folk(folk.intro().strip(), items(o)));
  }

  /** Thái Tuế (when related), Tam Tai (when met), sao, hạn; an item without wording is left out. */
  private List<FolkItem> items(FolkAgeOmens o) {
    List<FolkItem> items = new ArrayList<>();
    List<String> relations =
        o.thaiTue().stream().flatMap(r -> folk.thaiTue(r).map(String::strip).stream()).toList();
    if (!relations.isEmpty()) {
      String label =
          o.thaiTue().stream().map(RELATION_SHORT::get).collect(Collectors.joining(", "));
      items.add(
          new FolkItem(FolkKind.THAI_TUE, "Phạm Thái Tuế: " + label, String.join(" ", relations)));
    }
    o.tamTai()
        .flatMap(
            t ->
                folk.tamTai(t.position())
                    .map(x -> item(FolkKind.TAM_TAI, "Tam Tai " + t.position().vi(), x)))
        .ifPresent(items::add);
    o.sao()
        .flatMap(s -> folk.sao(s).map(x -> item(FolkKind.SAO, "Sao chiếu mệnh: " + s.vi(), x)))
        .ifPresent(items::add);
    o.han()
        .flatMap(h -> folk.han(h).map(x -> item(FolkKind.HAN, "Hạn: " + h.vi(), x)))
        .ifPresent(items::add);
    return items;
  }

  private static FolkItem item(FolkKind kind, String label, String text) {
    return new FolkItem(kind, label, text.strip());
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
