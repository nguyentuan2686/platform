package dev.platform.reading.tuvi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import dev.platform.llm.application.LlmGateway;
import dev.platform.llm.domain.LlmMessage;
import dev.platform.llm.domain.LlmRequest;
import dev.platform.reading.tuvi.application.folk.FolkTexts;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Age omens Task 5, the folk gate end to end: the repo's {@code knowledge/tuvi/folk.vi.jsonl} is
 * imported into Postgres as shipped ({@code draft}), so the store serves no folk record, the part
 * stays off, and a direct Tam Tai question gets the book's THÁI TUẾ NĂM line but no HẠN THEO TUỔI
 * line, and {@code GET /tuvi/year/{year}} gives the ring with {@code folk: null}.
 */
class FolkGateIT extends QaItSupport {

  @MockitoSpyBean LlmGateway gateway;
  @Autowired FolkTexts folk;

  @Test
  void a_draft_intro_keeps_every_folk_line_out_of_the_prompt() throws Exception {
    // the shipped file is imported, all draft: the gate key exists but is not served
    assertThat(
            jdbc.queryForList(
                "select distinct status from knowledge where key like 'tuvi:folk=%'", String.class))
        .containsExactly("draft");
    assertThat(
            jdbc.queryForObject(
                "select count(*) from knowledge where key = 'tuvi:folk=Intro'", Integer.class))
        .isEqualTo(1);
    assertThat(folk.enabled()).isFalse();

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
    assertThat(folk.enabled()).isFalse();
    // this Vietnam year: the daily fixture's yearly layer is Ngọ (2026), so the ring is there
    int year = java.time.Year.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).getValue();

    HttpResponse<String> res = send("GET", "/tuvi/year/" + year, null, ACCOUNT_BEARER);

    assertThat(res.statusCode()).as(res.body()).isEqualTo(200);
    tools.jackson.databind.JsonNode json = JSON.readTree(res.body());
    assertThat(json.has("folk")).isTrue();
    assertThat(json.get("folk").isNull()).isTrue();
    assertThat(json.get("thai_tue")).hasSize(4);
    assertThat(json.get("thai_tue").get(0).get("star").asString()).isEqualTo("ThaiTue");
    // the book's ring is not behind the folk gate: its approved reading is served
    assertThat(json.get("thai_tue").get(0).get("text").isString()).isTrue();
    assertThat(res.body()).doesNotContain("Tam Tai", "dân gian");
  }
}
