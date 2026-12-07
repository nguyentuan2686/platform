package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StarGroundingTest {

  private static final String PROMPT =
      "LÁ SỐ:\n- Cung Mệnh: Thái Dương (Hãm), Thiên Lương (Hãm, Hóa Khoa); gặp Triệt\n"
          + "- Cung Phu Thê: Cự Môn (Hãm)\nTHỜI VẬN:\n- Năm 2027 (năm sau): lưu niên ở cung Thiên"
          + " Di; Tứ Hóa năm: Thái Âm Hóa Lộc, Thiên Đồng Hóa Quyền, Thiên Cơ Hóa Khoa, Cự Môn Hóa"
          + " Kỵ; đại hạn ở cung Tử Tức (2020–2029)\n- KẾT LUẬN NĂM 2027: bình – ... (lý do: đại"
          + " hạn ở cung Phúc Đức có Liêm Trinh Hóa Lộc)";

  @Test
  void pairs_given_by_the_prompt_pass() {
    assertThat(
            StarGrounding.ungrounded(
                "Năm 2027 Thái Âm Hóa Lộc giúp con, còn Cự Môn Hóa Kỵ dễ gây hiểu lầm. Vì Thiên"
                    + " Lương Hóa Khoa ở Mệnh, con có quý nhân. Dù Liêm Trinh Hóa Lộc nâng đỡ...",
                PROMPT))
        .isEmpty();
  }

  /** Eval 2026-12-08: garbled or misattributed pairs read as chart facts. */
  @Test
  void a_garbled_or_misattributed_pair_is_ungrounded() {
    assertThat(StarGrounding.ungrounded("Nhờ Văn Xower Hóa Khoa, con học tốt.", PROMPT))
        .hasValueSatisfying(v -> assertThat(v).endsWith("Văn Xower Hóa Khoa"));
    assertThat(StarGrounding.ungrounded("Cự Mền Hóa Lộc mang tiền về.", PROMPT))
        .hasValueSatisfying(v -> assertThat(v).endsWith("Cự Mền Hóa Lộc"));
    assertThat(StarGrounding.ungrounded("Thái Âm Hóa Kỵ khiến con lo.", PROMPT))
        .hasValueSatisfying(v -> assertThat(v).endsWith("Thái Âm Hóa Kỵ"));
    assertThat(StarGrounding.ungrounded("Thái Dương Hóa Quyền giúp con.", PROMPT))
        .hasValueSatisfying(v -> assertThat(v).endsWith("Thái Dương Hóa Quyền"));
  }

  @Test
  void an_answer_without_stated_pairs_passes() {
    assertThat(StarGrounding.ungrounded("Hóa Lộc vào Phu Thê là duyên ngọt, con nhé.", PROMPT))
        .isEmpty();
  }
}
