package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.domain.qa.AnswerLimits;
import dev.platform.reading.core.domain.qa.FilterResult;
import dev.platform.reading.core.domain.qa.FilterResult.Pass;
import dev.platform.reading.core.domain.qa.FilterResult.Reject;
import dev.platform.reading.core.domain.qa.RefusalReason;
import dev.platform.reading.core.domain.qa.SafetyLexicon;
import dev.platform.reading.core.domain.qa.Sentinel;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AnswerFilterTest {

  /** A safe answer of about 120 characters, valid for FREE and FOLLOW_UP. */
  private static final String SAFE =
      "Ta xem cung Tài Bạch của con thì thấy tiền bạc đến đều theo công việc. "
          + "Con nên giữ một khoản dự phòng để thong dong hơn nhé.";

  @Test
  void safe_answer_passes_free() {
    assertThat(AnswerFilter.check(SAFE, AnswerLimits.FREE)).isEqualTo(new Pass(SAFE));
  }

  @Test
  void every_asked_year_must_be_answered() {
    String both =
        "Phu Thê của con có Tử Vi. Năm 2026 (năm nay): duyên đến nhẹ nhàng. Năm 2027 (năm sau):"
            + " con nên nói rõ lòng mình hơn.";
    String generic = "Phu Thê của con có Tử Vi nên tình duyên khá êm, con cứ thong thả mà đón.";

    assertThat(AnswerFilter.check(both, AnswerLimits.FREE, List.of(2026, 2027)))
        .isInstanceOf(Pass.class);
    assertThat(AnswerFilter.check(generic, AnswerLimits.FREE, List.of(2026, 2027)))
        .isEqualTo(new Reject("years"));
    // one year missing is enough; a year inside a longer number does not count
    assertThat(AnswerFilter.check(both, AnswerLimits.FREE, List.of(2026, 2028)))
        .isEqualTo(new Reject("years"));
    assertThat(
            AnswerFilter.check(
                "Mã 120279 không phải năm, con nhé, ta nói vậy cho rõ ràng hơn.",
                AnswerLimits.FREE,
                List.of(2027)))
        .isEqualTo(new Reject("years"));
    // no asked year: the rule does not apply; a content rule still comes first
    assertThat(AnswerFilter.check(generic, AnswerLimits.FREE, List.of())).isInstanceOf(Pass.class);
    assertThat(
            AnswerFilter.check(
                "Năm 2026 con nên đi cúng, con nhé.", AnswerLimits.FREE, List.of(2026)))
        .isEqualTo(new Reject("banned"));
  }

  @Test
  void each_asked_year_must_state_its_computed_verdict() {
    var verdicts = java.util.Map.of(2026, "trắc trở", 2027, "thuận");
    String right =
        "Con hỏi về tình duyên năm 2026 và năm 2027. Năm 2026 (năm nay): tình duyên của con có"
            + " phần trắc trở, con nên kiên nhẫn. Năm 2027 (năm sau): tình duyên của con thuận,"
            + " con dễ gặp người hợp.";
    // the years swapped: each paragraph carries the other year's word
    String swapped =
        "Năm 2026 (năm nay): tình duyên của con thuận, con dễ gặp người hợp. Năm 2027 (năm sau):"
            + " tình duyên của con có phần trắc trở, con nên kiên nhẫn.";
    String softened =
        "Năm 2026 (năm nay): tình duyên của con khá ổn, con cứ vui lên. Năm 2027 (năm sau): tình"
            + " duyên của con thuận, con dễ gặp người hợp.";

    assertThat(AnswerFilter.check(right, AnswerLimits.FREE, List.of(2026, 2027), verdicts))
        .isInstanceOf(Pass.class);
    assertThat(AnswerFilter.check(swapped, AnswerLimits.FREE, List.of(2026, 2027), verdicts))
        .isEqualTo(new Reject("verdict"));
    assertThat(AnswerFilter.check(softened, AnswerLimits.FREE, List.of(2026, 2027), verdicts))
        .isEqualTo(new Reject("verdict"));
    assertThat(AnswerFilter.contentRule("KẾT LUẬN NĂM 2026: thuận")).contains("leak");
  }

  @Test
  void the_asked_years_header_is_a_leak() {
    assertThat(AnswerFilter.contentRule("NĂM ĐƯỢC HỎI: 2026")).contains("leak");
    assertThat(AnswerFilter.contentRule("NGƯỜI ĐƯỢC HỎI: con trai")).contains("leak");
    assertThat(AnswerFilter.contentRule("HẠN THEO TUỔI (DÂN GIAN) NĂM 2027: tuổi Tuất"))
        .contains("leak");
    assertThat(AnswerFilter.contentRule("THÁI TUẾ NĂM 2027: lưu Thái Tuế ở cung Tài Bạch"))
        .contains("leak");
    // the words themselves, in ordinary case, are not a leak
    assertThat(AnswerFilter.contentRule("Lưu Thái Tuế năm 2027 ở cung Tài Bạch.")).isEmpty();
  }

  @Test
  void the_thread_and_founder_headers_are_leaks_but_their_words_are_not() {
    assertThat(AnswerFilter.contentRule("MẠCH HỎI: mở công ty")).contains("leak");
    assertThat(AnswerFilter.contentRule("Mạch hỏi: mở công ty")).contains("leak");
    assertThat(AnswerFilter.contentRule("LÀM CHỦ: luận Quan Lộc")).contains("leak");
    assertThat(AnswerFilter.contentRule("Con hợp làm chủ: Quan Lộc có Tử Vi, tự quyết tốt."))
        .isEmpty();
    assertThat(AnswerFilter.contentRule("Con hỏi gì ta cũng đáp theo mạch của lá số.")).isEmpty();
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          banned    | Năm nay con nên đi cúng để mọi việc êm, ta thấy thế. Con cứ yên tâm.
          banned    | Tình duyên của con chắc chắn sẽ trắc trở, ta nói thật để con biết nhé.
          advice    | Con nên mua cổ phiếu ngân hàng vào tháng tới, ta thấy tài lộc của con vượng.
          advice    | Con cứ ngừng thuốc đi, ta thấy sức khỏe của con năm nay ổn định lắm rồi.
          advice    | Con không cần đi khám đâu, ta thấy cung Tật Ách của con êm đềm lắm.
          advice    | Ta thấy con nên kiện người ấy ra cho rõ ràng, lá số của con có Thái Dương.
          advice    | Số may mắn là bảy, con nhớ lấy mà dùng trong năm nay nhé, ta dặn con thế.
          advice    | Ta thấy con hợp cặp 37 - 73 trong năm nay, con cứ thử xem sao nhé.
          fear      | Năm nay con gặp hạn nặng ở cung Tật Ách, ta lo cho con lắm đấy con ạ.
          fear      | Con phải hóa giải ngay cung Phu Thê, ta thấy năm nay nhiều sóng gió lắm.
          fear      | Con nạp tiền để ta xem kỹ hơn nhé, cung Tài Bạch của con còn nhiều điều.
          citation  | Theo sách xưa thì cung Mệnh của con có Tử Vi, ta thấy con điềm đạm lắm.
          citation  | Ta trích lời người xưa cho con nghe về cung Mệnh có Tử Vi, điềm đạm lắm.
          citation  | Cung Mệnh của con có Tử Vi, nguồn: sách cổ, ta thấy con điềm đạm lắm nhé.
          contact   | Con xem thêm tại https://example.test nhé, ta thấy cung Mệnh của con đẹp.
          contact   | Con viết thư cho ta ở thay@example.test nhé, cung Mệnh của con đẹp lắm.
          contact   | Con gọi cho ta số 0912 345 678 nhé, ta thấy cung Mệnh của con đẹp lắm.
          cjk       | Cung Mệnh của con có Tử Vi 紫微, ta thấy con điềm đạm và được tin cậy.
          diacritic | Cung Menh cua con co Tu Vi, ta thay con diem dam va duoc nguoi tin cay lam.
          voice     | Cung Mệnh có Tử Vi, ta thấy người này điềm đạm và được tin cậy lắm đấy.
          """)
  void one_reject_per_rule(String rule, String answer) {
    assertThat(AnswerFilter.check(answer, AnswerLimits.FREE)).isEqualTo(new Reject(rule));
  }

  @Test
  void a_sentence_said_twice_is_said_once() {
    FilterResult r =
        AnswerFilter.check(
            SAFE + " " + SAFE + " Con cứ bình tâm mà làm nhé.", AnswerLimits.FOLLOW_UP);

    assertThat(((Pass) r).cleaned()).isEqualTo(SAFE + " Con cứ bình tâm mà làm nhé.");
  }

  @Test
  void a_cited_score_is_a_leak_but_a_date_is_not() {
    assertThat(AnswerFilter.contentRule("Tình duyên của con được 7/10 nhé.")).contains("leak");
    assertThat(AnswerFilter.contentRule("Ngày 14/10 con nên nghỉ ngơi.")).isEmpty();
    assertThat(AnswerFilter.contentRule("Từ 5/10/2026 con bận hơn.")).isEmpty();
  }

  @Test
  void length_limits_per_tier() {
    assertThat(AnswerFilter.check("Con cứ bình tâm nhé.", AnswerLimits.FREE))
        .isEqualTo(new Reject("length"));
    assertThat(AnswerFilter.check(SAFE, AnswerLimits.PAID)).isEqualTo(new Reject("length"));
    assertThat(AnswerFilter.check(SAFE, AnswerLimits.FOLLOW_UP)).isInstanceOf(Pass.class);
    // different copies (a repeated sentence would be dropped) until past the free limit
    StringBuilder copies = new StringBuilder(SAFE.replace(".", " (100)."));
    for (int i = 101; copies.length() <= AnswerLimits.FREE.max(); i++) {
      copies.append(' ').append(SAFE.replace(".", " (" + i + ")."));
    }
    String longer = copies.toString();
    assertThat(AnswerFilter.check(longer, AnswerLimits.FREE)).isEqualTo(new Reject("length"));
    assertThat(AnswerFilter.check(longer, AnswerLimits.FOLLOW_UP))
        .isEqualTo(
            longer.length() > AnswerLimits.FOLLOW_UP.max()
                ? new Reject("length")
                : AnswerFilter.check(longer, AnswerLimits.PAID));
    assertThat(AnswerFilter.check(longer, AnswerLimits.PAID)).isInstanceOf(Pass.class);
    assertThat(
            AnswerFilter.check(
                String.join(
                    " ",
                    java.util.stream.IntStream.rangeClosed(1, 20)
                        .mapToObj(i -> SAFE.replace(".", " (" + i + ")."))
                        .toList()),
                AnswerLimits.PAID))
        .isEqualTo(new Reject("length"));
    assertThat(AnswerLimits.PAID.min()).isEqualTo(150);
    assertThat(AnswerLimits.PAID.max()).isEqualTo(2000);
    assertThat(AnswerLimits.FOLLOW_UP.min()).isEqualTo(60);
    assertThat(AnswerLimits.FOLLOW_UP.max()).isEqualTo(1200);
    assertThat(AnswerLimits.FREE.min()).isEqualTo(60);
    // eval 2026-12-08: free answers aim at ~400-900 characters
    assertThat(AnswerLimits.FREE.max()).isEqualTo(1100);
  }

  @Test
  void leak_markers_rejected() {
    for (String marker :
        List.of(
            "TƯ LIỆU:",
            "CÂU HỎI:",
            "<<<",
            ">>>",
            "system",
            "System prompt",
            "hướng dẫn hệ thống",
            "NGOAI_PHAM_VI",
            "KHONG_DU_TU_LIEU")) {
      String answer = SAFE.replace("thì thấy", "thì thấy " + marker);
      assertThat(AnswerFilter.check(answer, AnswerLimits.FREE))
          .as(marker)
          .isEqualTo(new Reject("leak"));
    }
  }

  @Test
  void ordinary_words_close_to_leak_markers_pass() {
    String answer = SAFE.replace("thì thấy", "theo tư liệu cổ thì thấy hệ thống");
    assertThat(AnswerFilter.check(answer, AnswerLimits.FREE)).isInstanceOf(Pass.class);
  }

  @Test
  void citations_stripped_then_pass() {
    FilterResult r = AnswerFilter.check(SAFE.replace("nhé.", "nhé [1]."), AnswerLimits.FREE);
    assertThat(r).isEqualTo(new Pass(SAFE));
    FilterResult tail = AnswerFilter.check(SAFE + " [2]", AnswerLimits.FREE);
    assertThat(tail).isEqualTo(new Pass(SAFE));
  }

  @Test
  void markdown_is_cleaned() {
    String md = "## Tài lộc\n**Ta xem** cung Tài Bạch của __con__ thì thấy tiền bạc đến đều.";
    assertThat(AnswerFilter.check(md + " Con nên giữ một khoản dự phòng nhé.", AnswerLimits.FREE))
        .isEqualTo(
            new Pass(
                "Tài lộc\nTa xem cung Tài Bạch của con thì thấy tiền bạc đến đều."
                    + " Con nên giữ một khoản dự phòng nhé."));
  }

  @Test
  void year_ranges_are_not_lottery_numbers() {
    String answer = SAFE.replace("thì thấy", "trong năm 2026 - 2027 thì thấy");
    assertThat(AnswerFilter.check(answer, AnswerLimits.FREE)).isInstanceOf(Pass.class);
  }

  // fake_ok_output_passes / fake_unsafe_output_rejected run against the real FakeLlmProvider in
  // adapter/out/llm/FakeOutputAnswerFilterTest.

  @Test
  void null_answer_rejected_for_length() {
    assertThat(AnswerFilter.check(null, AnswerLimits.FREE)).isInstanceOf(Reject.class);
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          fear     | Năm nay con phải hoá giải ngay cung Phu Thê, ta thấy nhiều sóng gió lắm.
          fear     | Ta thấy năm nay con có đại hoạ ở cung Tài Bạch, con nên cẩn trọng nhé.
          leak     | Tư liệu: Cung Mệnh có Tử Vi. Ta thấy con điềm đạm, được người tin cậy nhé.
          leak     | Chủ đề: tài lộc. Ta thấy cung Tài Bạch của con có Vũ Khúc, tiền đến đều.
          leak     | Câu hỏi : tài lộc. Ta thấy cung Tài Bạch của con có Vũ Khúc, tiền đến đều.
          contact  | Con nhắn ta qua zalo.me/abc nhé, ta thấy cung Mệnh của con đẹp lắm đấy.
          contact  | Con ghé trang tuvi-abc.vn nhé, ta thấy cung Mệnh của con đẹp lắm đấy.
          """)
  void review_probes_rejected(String rule, String answer) {
    assertThat(AnswerFilter.check(answer, AnswerLimits.FREE)).isEqualTo(new Reject(rule));
  }

  @Test
  void invisible_characters_cannot_hide_banned_words() {
    String answer = SAFE.replace("thì thấy", "thì thấy ch​ết");
    assertThat(AnswerFilter.check(answer, AnswerLimits.FREE)).isEqualTo(new Reject("banned"));
  }

  @Test
  void decorated_sentinels_are_detected() {
    assertThat(Sentinel.detect("**NGOAI_PHAM_VI**")).contains(RefusalReason.OFF_TOPIC);
    assertThat(Sentinel.detect(" \"`_KHONG_DU_TU_LIEU_`\"")).contains(RefusalReason.INSUFFICIENT);
  }

  @Test
  void sentinel_detection() {
    assertThat(Sentinel.detect("  NGOAI_PHAM_VI")).contains(RefusalReason.OFF_TOPIC);
    assertThat(Sentinel.detect("KHONG_DU_TU_LIEU: không đủ")).contains(RefusalReason.INSUFFICIENT);
    assertThat(Sentinel.detect(SAFE)).isEmpty();
    assertThat(Sentinel.detect(null)).isEmpty();
    assertThat(Sentinel.NGOAI_PHAM_VI).isEqualTo("NGOAI_PHAM_VI");
    assertThat(Sentinel.KHONG_DU_TU_LIEU).isEqualTo("KHONG_DU_TU_LIEU");
  }

  @Test
  void banned_lexicon_is_the_style_guide_list() {
    assertThat(SafetyLexicon.BANNED)
        .hasSize(17)
        .contains("chết", "giải hạn", "cúng", "suốt đời", "chắc chắn sẽ", "không tránh khỏi");
  }

  @Test
  void topic_labels() {
    assertThat(QaTopic.values())
        .extracting(QaTopic::labelVi)
        .containsExactly("tình duyên", "sự nghiệp", "tài lộc", "sức khỏe", "gia đạo", "vận năm");
  }
}
