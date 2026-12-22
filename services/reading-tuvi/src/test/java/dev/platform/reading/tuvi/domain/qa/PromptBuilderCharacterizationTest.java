package dev.platform.reading.tuvi.domain.qa;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.domain.qa.Prompt;
import dev.platform.reading.core.domain.qa.QuestionNormalizer;
import dev.platform.reading.core.domain.qa.Sentinel;
import dev.platform.reading.core.domain.qa.Turn;
import dev.platform.reading.tuvi.domain.ChartFixture;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class PromptBuilderCharacterizationTest {

  @Test
  void prompts_keep_their_exact_system_text_and_turns() throws IOException {
    assertThat(PromptBuilder.PROMPT_VERSION).isEqualTo(16);
    assertThat(Sentinel.KHONG_DU_TU_LIEU).isEqualTo("KHONG_DU_TU_LIEU");
    assertThat(Sentinel.NGOAI_PHAM_VI).isEqualTo("NGOAI_PHAM_VI");
    snapshot(
        "free",
        QaTopic.SuNghiep,
        "Công việc năm nay ra sao?",
        Map.of(),
        List.of(),
        PromptKind.FREE);
    snapshot(
        "paid-timing",
        QaTopic.VanNam,
        "Năm nay và năm sau có thuận không?",
        new TreeMap<>(
            Map.of(2026, ChartFixture.layer("QuanLoc"), 2027, ChartFixture.layer("TaiBach"))),
        List.of(),
        PromptKind.PAID);
    snapshot(
        "follow-up",
        QaTopic.TinhDuyen,
        "Con cần chú ý điều gì?",
        Map.of(),
        List.of(new Turn("Đường tình duyên ra sao?", "Con có thể xem xét kỹ hơn.")),
        PromptKind.FOLLOW_UP);
    // a follow-up that only points back at a founder question (prod 2026-12-13): MẠCH HỎI and
    // LÀM CHỦ lines, the business palaces
    snapshot(
        "follow-up-founder",
        QaTopic.SuNghiep,
        "Việc này về lâu dài có ổn không?",
        Map.of(),
        List.of(
            new Turn(
                "Năm sau tôi mở công ty riêng có thuận không?",
                "Con có Tử Vi ở Quan Lộc, việc riêng thuận.")),
        PromptKind.FOLLOW_UP);
    // a question read on a relative's chart (relatives, Task 7): the NGƯỜI ĐƯỢC HỎI line and the
    // way the asker and the relative are named
    snapshot(
        "relative",
        QaTopic.SucKhoe,
        "Con trai em năm nay sức khỏe thế nào?",
        Map.of(),
        List.of(),
        PromptKind.PAID,
        new AskedPerson("con_trai", "Minh", "male", 12),
        List.of());
    // age omens Task 5: the THÁI TUẾ NĂM and HẠN THEO TUỔI (DÂN GIAN) NĂM lines of an asked year
    dev.platform.reading.tuvi.domain.FlowLayer y2027 =
        new dev.platform.reading.tuvi.domain.FlowLayer(
            "TaiBach",
            "Wei",
            "Ding",
            List.of(),
            List.of(
                new dev.platform.reading.tuvi.domain.FlowLayer.FlowStar("ThaiTue", "TaiBach"),
                new dev.platform.reading.tuvi.domain.FlowLayer.FlowStar("TangMon", "PhuThe"),
                new dev.platform.reading.tuvi.domain.FlowLayer.FlowStar("BachHo", "QuanLoc"),
                new dev.platform.reading.tuvi.domain.FlowLayer.FlowStar("DieuKhach", "ThienDi")));
    snapshot(
        "folk-year",
        QaTopic.VanNam,
        "Năm 2027 tôi có phạm thái tuế, tam tai không?",
        Map.of(2027, y2027),
        List.of(),
        PromptKind.PAID,
        null,
        List.of(
            ThaiTueLines.line(ChartFixture.load(), y2027, 2027).orElseThrow(),
            FolkLines.line(
                dev.platform.reading.tuvi.domain.folk.FolkAgeOmens.of(
                        1994, dev.platform.reading.tuvi.domain.number.Gender.MALE, 2027)
                    .orElseThrow(),
                2027,
                false,
                false)));
  }

  private static void snapshot(
      String fixture,
      QaTopic topic,
      String question,
      Map<Integer, dev.platform.reading.tuvi.domain.FlowLayer> years,
      List<Turn> history,
      PromptKind kind)
      throws IOException {
    snapshot(fixture, topic, question, years, history, kind, null, List.of());
  }

  private static void snapshot(
      String fixture,
      QaTopic topic,
      String question,
      Map<Integer, dev.platform.reading.tuvi.domain.FlowLayer> years,
      List<Turn> history,
      PromptKind kind,
      AskedPerson person,
      List<String> yearLines)
      throws IOException {
    ThreadSubject subject =
        kind == PromptKind.FOLLOW_UP
            ? ThreadSubject.of(question, history.stream().map(Turn::question).toList())
            : ThreadSubject.own(question);
    var context =
        QaContextBuilder.build(
                ChartFixture.load(),
                years,
                topic,
                QuestionNormalizer.normalize(subject.selection()),
                TimingIntent.detect(question, 2026),
                2026)
            .withYearLines(yearLines);
    Prompt prompt =
        PromptBuilder.build(
            topic,
            "vi",
            List.of("Luận theo dữ kiện lá số."),
            context,
            question,
            history,
            kind,
            false,
            subject,
            person);
    StringBuilder contents =
        new StringBuilder("maxTokens=").append(prompt.maxTokens()).append('\n');
    for (Prompt.Msg message : prompt.messages()) {
      contents
          .append('\n')
          .append("=== ")
          .append(message.role())
          .append(" ===\n")
          .append(message.content())
          .append('\n');
    }
    Path path = Path.of("src/test/resources/characterization", fixture + ".txt");
    // UPDATE_SNAPSHOTS=1 rewrites the fixtures after an intended prompt change; review the diff
    // before committing.
    if (System.getenv("UPDATE_SNAPSHOTS") != null) {
      Files.writeString(path, contents.toString(), StandardCharsets.UTF_8);
    }
    assertThat(contents.toString())
        .isEqualTo(Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n"));
  }
}
