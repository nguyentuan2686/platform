package dev.platform.reading.tuvi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import dev.platform.llm.application.LlmGateway;
import dev.platform.llm.domain.LlmMessage;
import dev.platform.llm.domain.LlmRequest;
import dev.platform.reading.tuvi.application.folk.FolkTexts;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * The folk gate end to end on the repo's {@code knowledge/tuvi/folk.vi.jsonl}, imported into
 * Postgres. Each test sets the status of the records itself, so approving the file changes no test.
 * Closed ({@code draft}): the store serves no folk record, a direct Tam Tai question gets the
 * book's THÁI TUẾ NĂM line but no HẠN THEO TUỔI line, and {@code GET /tuvi/year/{year}} gives the
 * ring with {@code folk: null}. Open ({@code approved}): both carry the folk part in the real
 * texts.
 *
 * <p>The clock is fixed in 2026, the year of the daily fixture's yearly layer (Ngọ).
 */
@TestPropertySource(properties = "knowledge.refresh-interval=PT0.05S")
class FolkGateIT extends QaItSupport {

  @MockitoSpyBean LlmGateway gateway;
  @Autowired FolkTexts folk;
  private String shipped;

  @TestConfiguration
  static class FixedClock {
    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(Instant.parse("2026-12-20T03:00:00Z"), ZoneOffset.UTC);
    }
  }

  @BeforeEach
  void rememberTheShippedStatus() {
    shipped =
        jdbc.queryForObject(
            "select status from knowledge where key = 'tuvi:folk=Intro'", String.class);
  }

  /** The database is shared with the other ITs. */
  @AfterEach
  void restoreTheShippedStatus() {
    write(shipped);
  }

  private void write(String status) {
    jdbc.update("update knowledge set status = ? where key like 'tuvi:folk=%'", status);
    jdbc.update("update knowledge_meta set version = version + 1 where id = 1");
  }

  /** Sets every folk record to {@code status} and waits until the snapshot serves it so. */
  private void gate(String status) throws InterruptedException {
    write(status);
    boolean open = "approved".equals(status);
    Instant deadline = Instant.now().plusSeconds(30);
    while (folk.enabled() != open && Instant.now().isBefore(deadline)) {
      Thread.sleep(50);
    }
    assertThat(folk.enabled()).isEqualTo(open);
  }

  @Test
  void a_draft_intro_keeps_every_folk_line_out_of_the_prompt() throws Exception {
    assertThat(
            jdbc.queryForObject(
                "select count(*) from knowledge where key like 'tuvi:folk=%'", Integer.class))
        .isEqualTo(36);
    gate("draft");

    UUID id = UUID.randomUUID();
    HttpResponse<String> res =
        send(
            "POST",
            "/tuvi/qa/readings",
            ask(id, "PAID", "VanNam", "Năm nay tôi có phạm thái tuế, gặp tam tai không"),
            ACCOUNT_BEARER);
    assertThat(res.statusCode()).as(res.body()).isEqualTo(200);

    ArgumentCaptor<LlmRequest> sent = ArgumentCaptor.forClass(LlmRequest.class);
    verify(gateway, atLeastOnce()).complete(sent.capture());
    List<LlmMessage> messages = sent.getValue().messages();
    String user = messages.getLast().content();
    assertThat(user).contains("\nTHÁI TUẾ NĂM ").contains("lưu Thái Tuế ở cung");
    assertThat(user).doesNotContain("HẠN THEO TUỔI", "theo cách xem tuổi dân gian,");
  }

  @Test
  void the_year_overview_carries_the_ring_and_a_null_folk_part() throws Exception {
    gate("draft");

    HttpResponse<String> res = send("GET", "/tuvi/year/2026", null, ACCOUNT_BEARER);

    assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
    tools.jackson.databind.JsonNode json = JSON.readTree(res.body());
    assertThat(json.has("folk")).isTrue();
    assertThat(json.get("folk").isNull()).isTrue();
    assertThat(json.get("lunar_year").asInt()).isEqualTo(2026);
    assertThat(json.get("thai_tue")).hasSize(4);
    assertThat(json.get("thai_tue").get(0).get("star").asString()).isEqualTo("ThaiTue");
    // the book's ring is not behind the folk gate: its approved reading is served
    assertThat(json.get("thai_tue").get(0).get("text").isString()).isTrue();
    assertThat(res.body()).doesNotContain("Tam Tai", "dân gian");
  }

  /** Lunar 1994, male, in 2026: tuổi mụ 33, Vân Hớn, Thiên La, no Tam Tai. */
  @Test
  void approved_records_give_the_prompt_its_folk_line_and_passages() throws Exception {
    gate("approved");

    HttpResponse<String> res =
        send(
            "POST",
            "/tuvi/qa/readings",
            ask(
                UUID.randomUUID(),
                "PAID",
                "VanNam",
                "Năm nay tôi có phạm thái tuế, gặp tam tai không"),
            ACCOUNT_BEARER);
    assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
    assertThat(events(res.body()))
        .extracting(SseEvent::name)
        .contains("done")
        .doesNotContain("error");

    ArgumentCaptor<LlmRequest> sent = ArgumentCaptor.forClass(LlmRequest.class);
    verify(gateway, atLeastOnce()).complete(sent.capture());
    String user = sent.getValue().messages().getLast().content();
    assertThat(user)
        .contains("\nHẠN THEO TUỔI (DÂN GIAN) NĂM 2026: tuổi Tuất gặp năm Ngọ:")
        .contains("theo cách xem tuổi dân gian, sao chiếu mệnh Vân Hớn: ")
        .contains("theo cách xem tuổi dân gian, hạn Thiên La: ");
  }

  @Test
  void approved_records_give_the_year_overview_its_folk_part() throws Exception {
    gate("approved");

    HttpResponse<String> res = send("GET", "/tuvi/year/2026", null, ACCOUNT_BEARER);

    assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
    tools.jackson.databind.JsonNode part = JSON.readTree(res.body()).get("folk");
    assertThat(part.get("intro").asString()).contains("dân gian");
    assertThat(part.get("items")).hasSize(2);
    assertThat(part.get("items").get(0).get("label").asString())
        .isEqualTo("Sao chiếu mệnh: Vân Hớn");
    assertThat(part.get("items").get(1).get("label").asString()).isEqualTo("Hạn: Thiên La");
  }
}
