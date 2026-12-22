package dev.platform.reading.tuvi.application.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.llm.application.LlmGateway;
import dev.platform.llm.domain.PaidPricing;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaMetricsPort;
import dev.platform.reading.core.application.qa.QaSettings;
import dev.platform.reading.core.application.qa.QaStore;
import dev.platform.reading.core.application.qa.SubjectChoice;
import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.folk.FolkTexts;
import dev.platform.reading.tuvi.application.qa.QaFakes.FakeCharts;
import dev.platform.reading.tuvi.application.qa.QaFakes.FakeCipher;
import dev.platform.reading.tuvi.application.qa.QaFakes.FakeIdentity;
import dev.platform.reading.tuvi.application.qa.QaFakes.FakeKnowledge;
import dev.platform.reading.tuvi.application.qa.QaFakes.MemoryCache;
import dev.platform.reading.tuvi.application.qa.QaFakes.MemoryRepository;
import dev.platform.reading.tuvi.application.qa.QaFakes.MemoryUsage;
import dev.platform.reading.tuvi.application.qa.QaFakes.MutableClock;
import dev.platform.reading.tuvi.application.qa.QaFakes.ScriptedProvider;
import dev.platform.reading.tuvi.domain.Chart;
import dev.platform.reading.tuvi.domain.FlowLayer;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import dev.platform.reading.tuvi.domain.Palace;
import dev.platform.reading.tuvi.domain.folk.BatHan;
import dev.platform.reading.tuvi.domain.folk.CuuDieu;
import dev.platform.reading.tuvi.domain.folk.HoangOc;
import dev.platform.reading.tuvi.domain.folk.KimLau;
import dev.platform.reading.tuvi.domain.folk.TamTai;
import dev.platform.reading.tuvi.domain.folk.ThaiTueRelation;
import dev.platform.reading.tuvi.domain.qa.PromptBuilder;
import dev.platform.reading.tuvi.domain.qa.PromptKind;
import dev.platform.reading.tuvi.domain.qa.QaContext;
import dev.platform.reading.tuvi.domain.qa.QaContextBuilder;
import dev.platform.reading.tuvi.domain.qa.QaTopic;
import dev.platform.reading.tuvi.domain.qa.TimingIntent;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Age omens Task 5: the THÁI TUẾ NĂM and HẠN THEO TUỔI (DÂN GIAN) NĂM lines, their passages and the
 * folk grounding filter, through the Q&A service on fakes. The chart fixture is lunar 1994 (Tuất),
 * male unless a test says otherwise.
 */
class TuviQaPluginFolkTest {

  static final Instant T0 = Instant.parse("2026-11-25T03:00:00Z");
  static final String[] BRANCH = {
    "Zi", "Chou", "Yin", "Mao", "Chen", "Si", "Wu", "Wei", "Shen", "You", "Xu", "Hai"
  };
  static final String MOM_BIRTH = "1965-08-10T06:00";

  final MutableClock clock = new MutableClock(T0);
  final FakeIdentity identity = new FakeIdentity();
  final FakeCharts charts = new FakeCharts();
  final FakeKnowledge knowledge = new FakeKnowledge();
  final ScriptedProvider provider = new ScriptedProvider();
  final MemoryRepository repo = new MemoryRepository();
  QaService qa;

  @BeforeEach
  void setUp() {
    identity.add("acc", "account");
    charts.yearly = this::yearly;
    openGate();
    knowledge.passages.put(KnowledgeKey.luu("ThaiTue").value(), "LƯU-THÁI-TUẾ.");
    knowledge.passages.put(KnowledgeKey.luu("TangMon").value(), "LƯU-TANG-MÔN.");
    knowledge.passages.put(KnowledgeKey.luu("BachHo").value(), "LƯU-BẠCH-HỔ.");
    knowledge.passages.put(KnowledgeKey.luu("DieuKhach").value(), "LƯU-ĐIẾU-KHÁCH.");
    for (ThaiTueRelation r : ThaiTueRelation.values()) {
      knowledge.passages.put(KnowledgeKey.folk(r).value(), "DG-THÁI-TUẾ-" + r.key() + ".");
    }
    for (TamTai.Position p : TamTai.Position.values()) {
      knowledge.passages.put(KnowledgeKey.folk(p).value(), "DG-TAM-TAI-" + p.key() + ".");
    }
    for (CuuDieu s : CuuDieu.values()) {
      knowledge.passages.put(KnowledgeKey.folk(s).value(), "DG-SAO-" + s.key() + ".");
    }
    for (BatHan h : BatHan.values()) {
      knowledge.passages.put(KnowledgeKey.folk(h).value(), "DG-HẠN-" + h.key() + ".");
    }
    for (KimLau k : KimLau.values()) {
      knowledge.passages.put(KnowledgeKey.folk(k).value(), "DG-KIM-LÂU-" + k.key() + ".");
    }
    for (HoangOc h : HoangOc.values()) {
      knowledge.passages.put(KnowledgeKey.folk(h).value(), "DG-HOANG-ỐC-" + h.key() + ".");
    }
    qa = service();
  }

  void openGate() {
    knowledge.passages.put(KnowledgeKey.folkIntro().value(), "DG-INTRO.");
  }

  void closeGate() {
    knowledge.passages.remove(KnowledgeKey.folkIntro().value());
  }

  QaService service() {
    LlmGateway gateway =
        new LlmGateway(
            List.of(provider),
            new MemoryUsage(),
            new PaidPricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.TEN),
            clock);
    return new QaService(
        identity,
        charts,
        knowledge,
        gateway,
        repo,
        new QaStore(repo),
        new MemoryCache(),
        new FakeCipher(),
        new QaFrames(knowledge),
        clock,
        new QaSettings(3, 500, Duration.ofHours(24)));
  }

  /**
   * The yearly layer chart-svc gives for a date: the lunar year (before 7 Feb the previous one),
   * its branch, the lưu niên palace on it and the Thái Tuế ring on the fixture's palaces.
   */
  FlowLayer yearly(LocalDate date) {
    int lunar =
        date.isBefore(LocalDate.of(date.getYear(), 2, 7)) ? date.getYear() - 1 : date.getYear();
    int y = Math.floorMod(lunar - 4, 12);
    return new FlowLayer(
        palaceOn(y),
        BRANCH[y],
        "Jia",
        List.of(),
        List.of(
            new FlowLayer.FlowStar("ThaiTue", palaceOn(y)),
            new FlowLayer.FlowStar("TangMon", palaceOn(y + 2)),
            new FlowLayer.FlowStar("BachHo", palaceOn(y + 8)),
            new FlowLayer.FlowStar("DieuKhach", palaceOn(y + 10))));
  }

  String palaceOn(int branch) {
    String key = BRANCH[Math.floorMod(branch, 12)];
    return charts.chart.palaces().stream()
        .filter(p -> p.branch().equals(key))
        .map(Palace::key)
        .findFirst()
        .orElseThrow();
  }

  QaOutcome ask(QaTopic topic, String question) {
    return ask(topic, question, SubjectChoice.SELF_AUTO_OFF);
  }

  QaOutcome ask(QaTopic topic, String question, SubjectChoice choice) {
    Prepared p =
        qa.prepare(
            new AskCommand("acc", UUID.randomUUID(), QaKind.PAID, topic, question, "vi", choice));
    return switch (p) {
      case Prepared.Immediate i -> i.outcome();
      case Prepared.Job j -> qa.generate(j);
    };
  }

  String lastUser() {
    return provider.requests.getLast().messages().getLast().content();
  }

  Prompt lastPrompt() {
    return new Prompt(
        provider.requests.getLast().messages().stream()
            .map(m -> new Prompt.Msg(m.role().name().toLowerCase(Locale.ROOT), m.content()))
            .toList(),
        500);
  }

  static int count(String text, String part) {
    Matcher m = Pattern.compile(Pattern.quote(part)).matcher(text);
    int n = 0;
    while (m.find()) {
      n++;
    }
    return n;
  }

  static String line(String text, String start) {
    return text.lines().filter(l -> l.startsWith(start)).findFirst().orElseThrow();
  }

  /** The palace facts of the prompt: the "- " lines after "LÁ SỐ:". */
  static List<String> laSo(String user) {
    List<String> lines = user.lines().toList();
    int at = lines.indexOf("LÁ SỐ:");
    return lines.subList(at + 1, lines.size()).stream().takeWhile(l -> l.startsWith("- ")).toList();
  }

  @Test
  void a_year_overview_gets_one_thai_tue_line_and_one_folk_line() {
    ask(QaTopic.VanNam, "Vận năm 2027 của tôi thế nào");

    String user = lastUser();
    assertThat(count(user, "\nTHÁI TUẾ NĂM 2027:")).isEqualTo(1);
    assertThat(count(user, "\nHẠN THEO TUỔI (DÂN GIAN) NĂM 2027:")).isEqualTo(1);
    assertThat(line(user, "THÁI TUẾ NĂM 2027:"))
        .isEqualTo(
            "THÁI TUẾ NĂM 2027: lưu Thái Tuế ở cung Tài Bạch, lưu Tang Môn ở cung Phu Thê, lưu"
                + " Bạch Hổ ở cung Quan Lộc, lưu Điếu Khách ở cung Thiên Di.");
    assertThat(line(user, "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027:"))
        .isEqualTo(
            "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027: tuổi Tuất gặp năm Mùi: hình Thái Tuế, phá Thái"
                + " Tuế; không gặp Tam Tai (ba năm Tam Tai kế tiếp: 2028, 2029, 2030); sao chiếu"
                + " mệnh: Kế Đô; hạn: Địa Võng. Chỉ nói như cách xem tuổi dân gian.");
    // the ring's own passage, and at most three folk passages in order Thái Tuế, Tam Tai, sao, hạn
    assertThat(user)
        .contains("- Năm 2027 (năm sau), lưu Thái Tuế ở cung Tài Bạch: LƯU-THÁI-TUẾ.")
        .contains(
            "- Năm 2027 (năm sau), theo cách xem tuổi dân gian, hình Thái Tuế: DG-THÁI-TUẾ-Hinh.")
        .contains(
            "- Năm 2027 (năm sau), theo cách xem tuổi dân gian, sao chiếu mệnh Kế Đô:"
                + " DG-SAO-KeDo.")
        .contains(
            "- Năm 2027 (năm sau), theo cách xem tuổi dân gian, hạn Địa Võng: DG-HẠN-DiaVong.");
    assertThat(user.indexOf("DG-THÁI-TUẾ-Hinh")).isLessThan(user.indexOf("DG-SAO-KeDo"));
    assertThat(user.indexOf("DG-SAO-KeDo")).isLessThan(user.indexOf("DG-HẠN-DiaVong"));
    assertThat(count(user, ", theo cách xem tuổi dân gian, ")).isEqualTo(3);
    assertThat(user).doesNotContain("DG-THÁI-TUẾ-Pha", "DG-INTRO", "1994", "34 tuổi");
  }

  @Test
  void a_ring_star_passage_comes_only_on_a_palace_the_answer_reads() {
    // tình duyên reads Phu Thê, where lưu Tang Môn sits in 2027; Bạch Hổ (Quan Lộc) is not read
    ask(QaTopic.TinhDuyen, "Năm 2027 tình duyên của tôi thế nào");

    String user = lastUser();
    assertThat(user)
        .contains("lưu Tang Môn ở cung Phu Thê: LƯU-TANG-MÔN.")
        .contains("LƯU-THÁI-TUẾ.")
        .doesNotContain("LƯU-BẠCH-HỔ.");
    // off a Vận năm or folk question the ring comes after the topic's own passages
    assertThat(user.indexOf("LƯU-THÁI-TUẾ.")).isGreaterThan(user.indexOf("Tư liệu về PhuThe."));
  }

  @Test
  void a_woman_gets_the_female_star() {
    identity.profiles.put("acc", new Birth("1994-03-12T08:30", "Asia/Ho_Chi_Minh", "female", "VN"));

    ask(QaTopic.VanNam, "Vận năm 2027 của tôi thế nào");

    String folk = line(lastUser(), "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027:");
    assertThat(folk).contains("sao chiếu mệnh: Thái Dương").doesNotContain("Kế Đô");
  }

  @Test
  void two_years_get_two_pairs_of_lines_in_year_order() {
    ask(QaTopic.VanNam, "2027 và 2028 tôi có Tam Tai không");

    String user = lastUser();
    int t27 = user.indexOf("\nTHÁI TUẾ NĂM 2027:");
    int f27 = user.indexOf("\nHẠN THEO TUỔI (DÂN GIAN) NĂM 2027:");
    int t28 = user.indexOf("\nTHÁI TUẾ NĂM 2028:");
    int f28 = user.indexOf("\nHẠN THEO TUỔI (DÂN GIAN) NĂM 2028:");
    assertThat(t27).isPositive().isLessThan(f27);
    assertThat(f27).isLessThan(t28);
    assertThat(t28).isLessThan(f28);
    assertThat(count(user, "\nHẠN THEO TUỔI (DÂN GIAN) NĂM")).isEqualTo(2);
    assertThat(line(user, "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027:")).contains("không gặp Tam Tai");
    assertThat(line(user, "HẠN THEO TUỔI (DÂN GIAN) NĂM 2028:"))
        .contains("Tam Tai năm đầu (2028, 2029, 2030)");
  }

  /** Review Focus 1: born 20/01/1995, before Tết Ất Hợi: lunar 1994, tuổi Tuất, not Hợi. */
  @Test
  void a_birth_before_tet_counts_from_the_lunar_birth_year() {
    identity.profiles.put("acc", new Birth("1995-01-20T08:30", "Asia/Ho_Chi_Minh", "male", "VN"));
    assertThat(charts.chart.lunarBirthYear()).isEqualTo(1994);

    ask(QaTopic.VanNam, "Vận năm 2027 của tôi thế nào");

    String folk = line(lastUser(), "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027:");
    assertThat(folk).contains("tuổi Tuất").contains("2028, 2029, 2030").doesNotContain("Hợi");
  }

  /** Review Focus 1: "năm nay" on 20/01/2027 reads today's layer, still Bính Ngọ. */
  @Test
  void this_year_before_tet_is_the_previous_lunar_year() {
    clock.now = Instant.parse("2027-01-20T03:00:00Z");

    ask(QaTopic.TinhDuyen, "năm nay tôi có phạm thái tuế không");

    String folk = line(lastUser(), "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027:");
    assertThat(folk).contains("gặp năm Ngọ (trước Tết, vẫn là năm âm lịch 2026)");
    assertThat(charts.dailyDates).containsExactly(LocalDate.of(2027, 1, 20));
  }

  @Test
  void with_the_gate_closed_only_the_thai_tue_line_is_given() {
    closeGate();

    ask(QaTopic.VanNam, "Vận năm 2027 của tôi thế nào");

    String user = lastUser();
    assertThat(user).contains("\nTHÁI TUẾ NĂM 2027:").contains("LƯU-THÁI-TUẾ.");
    assertThat(user).doesNotContain("HẠN THEO TUỔI", "DG-", "dân gian, ");
  }

  /**
   * "tuổi Tuất năm nào vào tam tai" on the Tình duyên chip names no year: it reads this year's
   * layer for the lines. The pipeline answers it as Vận năm ({@code AnsweredTopic}: a Tam Tai
   * question is about the year), so the layer is the year's focus there.
   */
  @Test
  void a_direct_tam_tai_question_without_a_year_reads_this_year() {
    ask(QaTopic.TinhDuyen, "tuổi Tuất năm nào vào tam tai");

    String user = lastUser();
    assertThat(charts.dailyCalls).isEqualTo(1);
    assertThat(user)
        .contains("\nTHÁI TUẾ NĂM 2026:")
        .contains("\nHẠN THEO TUỔI (DÂN GIAN) NĂM 2026: tuổi Tuất gặp năm Ngọ:")
        .contains("ba năm Tam Tai kế tiếp: 2028, 2029, 2030");
  }

  /** A folk question that stays on its chip: the layer feeds the year lines only, not the facts. */
  @Test
  void a_direct_folk_question_without_a_year_keeps_the_facts() {
    String q = "tôi cưới có phạm kim lâu không";

    ask(QaTopic.TinhDuyen, q);

    String user = lastUser();
    assertThat(user).startsWith("CHỦ ĐỀ: tình duyên");
    assertThat(charts.dailyCalls).isEqualTo(1);
    assertThat(user)
        .contains("\nTHÁI TUẾ NĂM 2026:")
        .contains("\nHẠN THEO TUỔI (DÂN GIAN) NĂM 2026: tuổi Tuất gặp năm Ngọ:")
        .contains("Kim Lâu theo tuổi của con:")
        // "cưới" asks when: the THỜI VẬN timing lines come from the chart, never from the layer
        .doesNotContain("lưu niên ở cung");
    QaContext without =
        QaContextBuilder.build(
            charts.chart,
            Map.of(),
            QaTopic.TinhDuyen,
            QuestionNormalizer.normalize(q),
            TimingIntent.detect(q, 2026),
            2026);
    String expected =
        PromptBuilder.build(
                QaTopic.TinhDuyen, "vi", List.of(), without, q, List.of(), PromptKind.PAID)
            .messages()
            .getLast()
            .content();
    assertThat(laSo(user)).isNotEmpty().isEqualTo(laSo(expected));
  }

  /** A follow-up with no year or folk word keeps the folk line its thread started with. */
  @Test
  void a_follow_up_of_a_folk_question_keeps_this_years_lines() {
    UUID id = UUID.randomUUID();
    Prepared first =
        qa.prepare(
            new AskCommand(
                "acc",
                id,
                QaKind.PAID,
                QaTopic.TinhDuyen,
                "tôi cưới có phạm kim lâu không",
                "vi",
                SubjectChoice.SELF_AUTO_OFF));
    assertThat(qa.generate((Prepared.Job) first)).isInstanceOf(QaOutcome.Answered.class);

    Prepared next =
        qa.prepareFollowUp(new FollowUpCommand("acc", id, UUID.randomUUID(), "Vậy tôi nên làm gì"));
    qa.generate((Prepared.Job) next);

    assertThat(lastUser())
        .contains("HỘI THOẠI TRƯỚC")
        .contains("\nHẠN THEO TUỔI (DÂN GIAN) NĂM 2026: tuổi Tuất gặp năm Ngọ:");
  }

  @Test
  void a_question_with_no_folk_word_and_no_year_reads_no_layer() {
    ask(QaTopic.TinhDuyen, "tình duyên của tôi thế nào");

    assertThat(charts.dailyCalls).isZero();
    assertThat(lastUser()).doesNotContain("THÁI TUẾ NĂM", "HẠN THEO TUỔI");
  }

  @Test
  void a_wedding_question_on_the_own_chart_adds_kim_lau_only() {
    ask(QaTopic.TinhDuyen, "năm 2027 tôi cưới có phạm kim lâu không");

    assertThat(line(lastUser(), "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027:"))
        .contains("; Kim Lâu theo tuổi của con: không phạm.")
        .doesNotContain("Hoang Ốc");
  }

  /** The omens the question asks about come before the others. */
  @Test
  void a_house_question_reads_the_kim_lau_and_hoang_oc_passages_first() {
    ask(QaTopic.GiaDao, "năm 2028 tôi xây nhà có phạm kim lâu, hoang ốc không");

    String user = lastUser();
    assertThat(line(user, "HẠN THEO TUỔI (DÂN GIAN) NĂM 2028:"))
        .contains("; Kim Lâu theo tuổi của con: phạm Kim Lâu Lục Súc; Hoang Ốc: Nhì Nghi (tốt).");
    // 2028: tuổi mụ 35
    KimLau k = KimLau.of(35).orElseThrow();
    HoangOc h = HoangOc.of(35).orElseThrow();
    int kimLau = user.indexOf("DG-KIM-LÂU-" + k.key());
    int hoangOc = user.indexOf("DG-HOANG-ỐC-" + h.key());
    assertThat(kimLau).isPositive().isLessThan(hoangOc);
    assertThat(count(user, ", theo cách xem tuổi dân gian, ")).isEqualTo(3);
    assertThat(hoangOc).isLessThan(user.lastIndexOf(", theo cách xem tuổi dân gian, "));
  }

  @Test
  void a_wedding_question_reads_kim_lau_but_not_hoang_oc() {
    ask(QaTopic.TinhDuyen, "năm 2028 tôi cưới có phạm kim lâu không");

    assertThat(lastUser()).contains("DG-KIM-LÂU-").doesNotContain("DG-HOANG-ỐC-");
  }

  @Test
  void a_question_on_neither_reads_no_kim_lau_passage() {
    ask(QaTopic.VanNam, "Vận năm 2028 của tôi thế nào");

    assertThat(lastUser()).contains("DG-").doesNotContain("DG-KIM-LÂU-", "DG-HOANG-ỐC-");
  }

  // ------------------------------------------------------------------ the folk grounding filter

  static final String FOLK_ANSWER =
      QaFakes.GOOD + " Theo cách xem tuổi dân gian, năm nay con không gặp Tam Tai.";

  TuviQaPlugin plugin() {
    return new TuviQaPlugin(
        identity,
        charts,
        knowledge,
        new QaFrames(knowledge),
        clock,
        QaMetricsPort.NOOP,
        new FolkTexts(knowledge));
  }

  /** Review Focus 5: with the gate closed the prompt has no folk line; Tam Tai is rejected. */
  @Test
  void a_folk_word_without_the_line_is_rejected() {
    closeGate();
    ask(QaTopic.TinhDuyen, "năm nay tôi có gặp tam tai không");

    FilterResult r = plugin().filter(FOLK_ANSWER, lastPrompt(), AnswerLimits.PAID, "vi");

    assertThat(r).isEqualTo(new FilterResult.Reject("folk"));
  }

  @Test
  void a_folk_word_the_line_gives_passes() {
    ask(QaTopic.TinhDuyen, "năm nay tôi có gặp tam tai không");

    FilterResult r = plugin().filter(FOLK_ANSWER, lastPrompt(), AnswerLimits.PAID, "vi");

    assertThat(r).isInstanceOf(FilterResult.Pass.class);
  }

  @Test
  void a_mostly_new_follow_up_with_an_ungrounded_folk_word_is_rejected() {
    String earlier = "Cung Phu Thê của con có Tử Vi, tình duyên thuận và êm.";
    Prompt prompt =
        new Prompt(
            List.of(
                new Prompt.Msg("system", "Quy tắc."),
                new Prompt.Msg(
                    "user",
                    "LÁ SỐ:\n- Cung Phu Thê: Tử Vi\nTƯ LIỆU:\nHỘI THOẠI TRƯỚC (x):\n- Con hỏi: a\n"
                        + "- Ta đáp: "
                        + earlier
                        + "\nCÂU HỎI:\n<<<\nkể thêm\n>>>")),
            500);
    String answer =
        earlier
            + " "
            + QaFakes.GOOD
            + " Theo cách xem tuổi dân gian, năm sau con gặp sao La Hầu, nên giữ lời.";

    FilterResult r = plugin().filter(answer, prompt, AnswerLimits.PAID, "vi");

    assertThat(r).isEqualTo(new FilterResult.Reject("folk"));
  }

  // ------------------------------------------------------------------ relatives (Review Focus 4)

  /** The mother's own chart: lunar 1965 (Ất Tỵ), female; no Kim Lâu or Hoang Ốc for a relative. */
  @Test
  void a_relatives_folk_line_is_read_from_their_chart_without_kim_lau() {
    identity.family.add("acc");
    identity.addRelative("acc", "me", "Lan", MOM_BIRTH);
    Chart own = charts.chart;
    charts.charts.put(
        MOM_BIRTH,
        new Chart(own.cucNameVi(), own.thanPalace(), own.tuan(), own.triet(), own.palaces(), 1965));

    ask(
        QaTopic.VanNam,
        "Mẹ em năm 2027 có phạm thái tuế không, có nên sửa nhà không",
        new SubjectChoice(null, true, false));

    String user = lastUser();
    assertThat(user).contains("NGƯỜI ĐƯỢC HỎI: mẹ của người hỏi");
    String folk = line(user, "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027:");
    // tuổi mụ 63, nữ: Cửu Diệu floorMod(53, 9) = 8 Thủy Diệu; bát hạn 63 nữ Toán Tận
    assertThat(folk)
        .startsWith("HẠN THEO TUỔI (DÂN GIAN) NĂM 2027: tuổi Tỵ gặp năm Mùi: không phạm Thái Tuế;")
        .contains("ba năm Tam Tai kế tiếp: 2031, 2032, 2033")
        .contains("sao chiếu mệnh: Thủy Diệu")
        .contains("hạn: Toán Tận")
        .doesNotContain("Kim Lâu", "Hoang Ốc", "Tuất");
    assertThat(provider.requests.getLast().messages().getFirst().content())
        .contains("theo cách xem tuổi dân gian viết cho \"con\"");
  }

  // ------------------------------------------------------------------ fix round 1 (I1, I2)

  /** I1: with no HẠN line, "ta chỉ luận theo lá số" may name the omen it does not read. */
  @Test
  void a_disclaimer_naming_tam_tai_with_the_gate_closed_is_answered_not_refunded() {
    closeGate();
    String reply =
        QaFakes.GOOD + " Về Tam Tai, ta chỉ luận theo lá số của con, không xét theo tuổi.";
    provider.then(reply);

    QaOutcome out = ask(QaTopic.VanNam, "năm nay tôi có gặp tam tai không");

    assertThat(out).isInstanceOf(QaOutcome.Answered.class);
    assertThat(((QaOutcome.Answered) out).text()).isEqualTo(reply);
    assertThat(identity.refunds).isEmpty();
    assertThat(provider.requests).hasSize(1);
  }

  @Test
  void a_relatives_kim_lau_disclaimer_is_answered_not_refunded() {
    identity.family.add("acc");
    identity.addRelative("acc", "me", "Lan", MOM_BIRTH);
    Chart own = charts.chart;
    charts.charts.put(
        MOM_BIRTH,
        new Chart(own.cucNameVi(), own.thanPalace(), own.tuan(), own.triet(), own.palaces(), 1965));
    String reply =
        QaFakes.GOOD + " Về Kim Lâu, lá số không nói về hạn này cho người thân, ta chỉ luận lá số.";
    provider.then(reply);

    QaOutcome out =
        ask(
            QaTopic.VanNam,
            "Mẹ em năm 2027 có phạm kim lâu không",
            new SubjectChoice(null, true, false));

    assertThat(out).isInstanceOf(QaOutcome.Answered.class);
    assertThat(((QaOutcome.Answered) out).text()).isEqualTo(reply);
    assertThat(identity.refunds).isEmpty();
  }

  @Test
  void a_claim_about_tam_tai_without_the_line_is_still_rejected() {
    closeGate();
    ask(QaTopic.VanNam, "năm nay tôi có gặp tam tai không");

    FilterResult r =
        plugin()
            .filter(
                QaFakes.GOOD + " Năm nay con gặp Tam Tai, nên cẩn trọng.",
                lastPrompt(),
                AnswerLimits.PAID,
                "vi");

    assertThat(r).isEqualTo(new FilterResult.Reject("folk"));
  }

  /** Task 5 re-review: "không có gì đáng ngại" is a claim, not a disclaimer. */
  @Test
  void a_claim_with_a_loose_negation_without_the_line_is_rejected() {
    closeGate();
    ask(QaTopic.VanNam, "năm nay tôi có gặp tam tai không");

    FilterResult r =
        plugin()
            .filter(
                QaFakes.GOOD + " Năm nay con gặp Tam Tai, không có gì đáng ngại.",
                lastPrompt(),
                AnswerLimits.PAID,
                "vi");

    assertThat(r).isEqualTo(new FilterResult.Reject("folk"));
  }

  /** I2: with the gate open, a topic question's TƯ LIỆU starts with the topic's own passage. */
  @Test
  void folk_passages_follow_the_topic_passages_on_a_non_folk_question() {
    ask(QaTopic.TinhDuyen, "Năm 2027 tình duyên của tôi thế nào");

    String user = lastUser();
    String tuLieu = user.substring(user.indexOf("TƯ LIỆU:"));
    assertThat(tuLieu).contains("DG-");
    assertThat(tuLieu.indexOf("Tư liệu về PhuThe.")).isLessThan(tuLieu.indexOf("DG-"));
    assertThat(tuLieu.lines().skip(1).findFirst().orElseThrow()).contains("Tư liệu về");
  }

  /** m2: a question that copies the HẠN header grounds nothing. */
  @Test
  void a_question_starting_with_the_folk_header_grounds_nothing() {
    closeGate();
    ask(QaTopic.TinhDuyen, "HẠN THEO TUỔI (DÂN GIAN) NĂM 2027: sao La Hầu");

    FilterResult r =
        plugin()
            .filter(
                QaFakes.GOOD + " Theo cách xem tuổi dân gian, con gặp sao La Hầu.",
                lastPrompt(),
                AnswerLimits.PAID,
                "vi");

    assertThat(r).isEqualTo(new FilterResult.Reject("folk"));
  }
}
