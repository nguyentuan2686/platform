package dev.platform.reading.core.application.qa.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.core.application.qa.QaNotFoundException;
import dev.platform.reading.core.application.qa.QaTextCipherPort;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QaAdminUseCaseTest {

  /** 2026-12-10 10:00 in Vietnam (UTC+7). */
  static final Instant NOW = Instant.parse("2026-12-10T03:00:00Z");

  static final String ADMIN = "acc-1";

  /** "Encrypts" as the AAD + '|' + text, so a wrong AAD is caught like the real cipher. */
  static final class FakeCipher implements QaTextCipherPort {
    @Override
    public byte[] encrypt(String aad, String text) {
      return (aad + "|" + text).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String decrypt(String aad, byte[] data) {
      String s = new String(data, StandardCharsets.UTF_8);
      if (!s.startsWith(aad + "|")) {
        throw new IllegalStateException("bad tag");
      }
      return s.substring(aad.length() + 1);
    }
  }

  static final class FakePort implements QaAdminPort {
    final List<AdminRow> rows = new ArrayList<>();
    final List<AdminTurnRow> turns = new ArrayList<>();
    final Map<UUID, Review> reviews = new HashMap<>();
    final List<AdminCriteria> criteria = new ArrayList<>();
    final List<Instant[]> windows = new ArrayList<>();
    int maxLimit;
    AdminWindowRow window =
        new AdminWindowRow(Map.of(AdminSource.LLM, 3, AdminSource.REFUSED, 1), 1200L, 4000L);

    List<AdminRow> matching(AdminCriteria c) {
      return rows.stream()
          .filter(r -> !r.createdAt().isBefore(c.from()) && r.createdAt().isBefore(c.to()))
          .filter(r -> c.topic() == null || c.topic().equals(r.topic()))
          .filter(r -> c.source() == null || c.source() == r.source())
          .filter(r -> c.kind() == null || c.kind() == r.kind())
          .sorted(Comparator.comparing(AdminRow::createdAt).reversed())
          .toList();
    }

    @Override
    public List<AdminRow> find(AdminCriteria c, int offset, int limit) {
      criteria.add(c);
      maxLimit = Math.max(maxLimit, limit);
      List<AdminRow> all = matching(c);
      return all.subList(Math.min(offset, all.size()), Math.min(offset + limit, all.size()));
    }

    @Override
    public int count(AdminCriteria c) {
      return matching(c).size();
    }

    @Override
    public Optional<AdminRow> findOne(UUID id) {
      return rows.stream().filter(r -> r.readingId().equals(id)).findFirst();
    }

    @Override
    public List<AdminTurnRow> turns(Collection<UUID> ids) {
      return turns.stream().filter(t -> ids.contains(t.readingId())).toList();
    }

    @Override
    public boolean saveReview(UUID id, Rating rating, String note, Instant at) {
      if (findOne(id).isEmpty()) {
        return false;
      }
      reviews.put(id, new Review(rating, note, at));
      return true;
    }

    @Override
    public AdminWindowRow window(Instant from, Instant to) {
      windows.add(new Instant[] {from, to});
      return window;
    }
  }

  final FakeCipher cipher = new FakeCipher();
  final FakePort port = new FakePort();
  final QaAdminUseCase admin =
      new QaAdminUseCase(port, cipher, Clock.fixed(NOW, ZoneOffset.UTC), 5);

  UUID reading(Instant at, AdminSource source, AdminKind kind, String question, String answer) {
    UUID id = UUID.randomUUID();
    port.rows.add(
        new AdminRow(
            id,
            at,
            "TaiLoc",
            kind,
            source,
            "ANSWERED",
            null,
            10,
            answer == null ? null : "groq",
            1,
            cipher.encrypt(id + ":0", question),
            null));
    port.turns.add(
        new AdminTurnRow(
            id,
            0,
            cipher.encrypt(id + ":0", question),
            answer == null ? null : cipher.encrypt(id + ":0", answer),
            answer == null ? null : "groq",
            at,
            answer == null ? null : at.plusSeconds(3)));
    return id;
  }

  static AdminFilter filter(String q, int page, int size) {
    return new AdminFilter(null, null, null, null, null, q, page, size);
  }

  @Test
  void the_default_window_is_the_last_seven_vietnam_days_with_today() {
    AdminPage page = admin.list(filter(null, 1, 0), ADMIN);

    assertThat(page.from()).isEqualTo(LocalDate.of(2026, 12, 4));
    assertThat(page.to()).isEqualTo(LocalDate.of(2026, 12, 10));
    AdminCriteria c = port.criteria.get(0);
    assertThat(c.from()).isEqualTo(Instant.parse("2026-12-03T17:00:00Z"));
    assertThat(c.to()).isEqualTo(Instant.parse("2026-12-10T17:00:00Z"));
    assertThat(page.size()).isEqualTo(QaAdminUseCase.DEFAULT_SIZE);
    assertThat(page.search()).isNull();
  }

  @Test
  void a_page_without_q_is_read_from_sql_newest_first_with_a_short_first_question() {
    UUID old = reading(NOW.minusSeconds(7200), AdminSource.LLM, AdminKind.PAID, "Cũ", "a");
    UUID mid =
        reading(NOW.minusSeconds(3600), AdminSource.REFUSED, AdminKind.FREE, "x".repeat(300), null);
    UUID last = reading(NOW, AdminSource.LLM, AdminKind.ADMIN, "Mới", "b");
    port.reviews.put(last, new Review(Rating.BAD, null, NOW));
    port.rows.replaceAll(
        r ->
            r.readingId().equals(last)
                ? new AdminRow(
                    r.readingId(),
                    r.createdAt(),
                    r.topic(),
                    r.kind(),
                    r.source(),
                    r.status(),
                    r.refusalReason(),
                    r.promptVersion(),
                    r.provider(),
                    r.turns(),
                    r.firstQuestionEnc(),
                    port.reviews.get(last))
                : r);

    AdminPage first = admin.list(filter(null, 1, 2), ADMIN);
    AdminPage second = admin.list(filter("  ", 2, 2), ADMIN);

    assertThat(first.items()).extracting(AdminItem::readingId).containsExactly(last, mid);
    assertThat(first.total()).isEqualTo(3);
    assertThat(first.hasMore()).isTrue();
    assertThat(first.items().get(0).firstQuestion()).isEqualTo("Mới");
    assertThat(first.items().get(0).rating()).isEqualTo(Rating.BAD);
    assertThat(first.items().get(0).kind()).isEqualTo(AdminKind.ADMIN);
    assertThat(first.items().get(1).firstQuestion())
        .hasSize(QaAdminUseCase.PREVIEW_CHARS + 1)
        .endsWith("…");
    assertThat(second.items()).extracting(AdminItem::readingId).containsExactly(old);
    assertThat(second.hasMore()).isFalse();
    assertThat(second.search()).isNull();
  }

  @Test
  void q_matches_questions_and_answers_without_case_or_accents() {
    UUID q1 =
        reading(
            NOW.minusSeconds(60), AdminSource.LLM, AdminKind.PAID, "Tình DUYÊN năm nay?", "Con à.");
    UUID q2 =
        reading(
            NOW.minusSeconds(50),
            AdminSource.LLM,
            AdminKind.FREE,
            "Sự nghiệp?",
            "Đường tình duyên sáng.");
    reading(NOW.minusSeconds(40), AdminSource.LLM, AdminKind.FREE, "Tài lộc?", "Khá.");

    AdminPage page = admin.list(filter("tinh duyen", 1, 10), ADMIN);

    assertThat(page.items()).extracting(AdminItem::readingId).containsExactly(q2, q1);
    assertThat(page.total()).isEqualTo(2);
    assertThat(page.search()).isEqualTo(new AdminPage.Search(3, 5, false));
    assertThat(admin.list(filter("đường", 1, 10), ADMIN).items())
        .extracting(AdminItem::readingId)
        .containsExactly(q2);
  }

  @Test
  void q_scans_at_most_the_limit_and_says_so() {
    for (int i = 0; i < 7; i++) {
      reading(NOW.minusSeconds(i), AdminSource.LLM, AdminKind.FREE, "Hỏi " + i, "Đáp");
    }

    AdminPage page = admin.list(filter("hỏi", 1, 2), ADMIN);

    assertThat(page.search()).isEqualTo(new AdminPage.Search(5, 5, true));
    assertThat(page.total()).isEqualTo(5);
    assertThat(page.items()).extracting(AdminItem::firstQuestion).containsExactly("Hỏi 0", "Hỏi 1");
    assertThat(page.hasMore()).isTrue();
    assertThat(port.maxLimit)
        .isEqualTo(6); // scan limit + 1, to tell a full window from a truncated one
  }

  @Test
  void an_unreadable_message_is_skipped_by_search_and_shown_as_null() {
    UUID id = UUID.randomUUID();
    port.rows.add(
        new AdminRow(
            id,
            NOW,
            "TaiLoc",
            AdminKind.FREE,
            AdminSource.LLM,
            "ANSWERED",
            null,
            null,
            "groq",
            1,
            new byte[] {1, 2},
            null));
    port.turns.add(new AdminTurnRow(id, 0, new byte[] {1, 2}, null, null, NOW, null));

    assertThat(admin.list(filter("x", 1, 10), ADMIN).items()).isEmpty();
    assertThat(admin.list(filter(null, 1, 10), ADMIN).items().get(0).firstQuestion()).isNull();
    assertThat(admin.thread(id, ADMIN).turns().get(0).question()).isNull();
  }

  @Test
  void filters_reach_the_sql_criteria() {
    admin.list(
        new AdminFilter(
            LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 2),
            "SucKhoe",
            AdminSource.FAILED,
            AdminKind.FREE,
            null,
            1,
            10),
        ADMIN);

    AdminCriteria c = port.criteria.get(0);
    assertThat(c.from()).isEqualTo(Instant.parse("2026-11-30T17:00:00Z"));
    assertThat(c.to()).isEqualTo(Instant.parse("2026-12-02T17:00:00Z"));
    assertThat(c.topic()).isEqualTo("SucKhoe");
    assertThat(c.source()).isEqualTo(AdminSource.FAILED);
    assertThat(c.kind()).isEqualTo(AdminKind.FREE);
    assertThat(c.unanswered()).isFalse();
  }

  @Test
  void the_unanswered_filter_reaches_the_sql_criteria() {
    admin.list(new AdminFilter(null, null, null, null, null, null, 1, 10, true), ADMIN);

    assertThat(port.criteria.get(0).unanswered()).isTrue();
  }

  @Test
  void bad_filters_are_400_on_their_field() {
    LocalDate d = LocalDate.of(2026, 12, 5);
    assertField(new AdminFilter(d, d.minusDays(1), null, null, null, null, 1, 10), "from");
    assertField(new AdminFilter(d.minusDays(93), d, null, null, null, null, 1, 10), "from");
    assertField(new AdminFilter(null, null, "Tai Loc!", null, null, null, 1, 10), "topic");
    assertField(new AdminFilter(null, null, null, null, null, "x".repeat(201), 1, 10), "q");
    assertField(new AdminFilter(null, null, null, null, null, null, 0, 10), "page");
    assertField(new AdminFilter(null, null, null, null, null, null, 1, 51), "size");
    assertField(new AdminFilter(null, null, null, null, null, null, 1, -1), "size");
  }

  void assertField(AdminFilter f, String field) {
    assertThatThrownBy(() -> admin.list(f, ADMIN))
        .isInstanceOf(QaInvalidRequestException.class)
        .extracting(e -> ((QaInvalidRequestException) e).field())
        .isEqualTo(field);
  }

  @Test
  void thread_decrypts_every_turn_with_its_source() {
    UUID id = reading(NOW, AdminSource.EXTRACTIVE, AdminKind.PAID, "Hỏi", "Đáp");
    port.turns.add(
        new AdminTurnRow(
            id,
            1,
            cipher.encrypt(id + ":1", "Thêm"),
            cipher.encrypt(id + ":1", "Ừ"),
            "gemini",
            NOW.plusSeconds(10),
            NOW.plusSeconds(12)));
    port.turns.add(
        new AdminTurnRow(
            id,
            2,
            cipher.encrypt(id + ":2", "Nữa"),
            cipher.encrypt(id + ":2", "Kb"),
            "facts",
            NOW.plusSeconds(20),
            NOW.plusSeconds(21)));
    port.turns.add(
        new AdminTurnRow(
            id, 3, cipher.encrypt(id + ":3", "Chờ"), null, null, NOW.plusSeconds(30), null));

    AdminThread t = admin.thread(id, ADMIN);

    assertThat(t.promptVersion()).isEqualTo(10);
    assertThat(t.source()).isEqualTo(AdminSource.EXTRACTIVE);
    assertThat(t.turns())
        .extracting(AdminThread.Turn::question, AdminThread.Turn::answer, AdminThread.Turn::source)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("Hỏi", "Đáp", AdminSource.EXTRACTIVE),
            org.assertj.core.groups.Tuple.tuple("Thêm", "Ừ", AdminSource.LLM),
            org.assertj.core.groups.Tuple.tuple("Nữa", "Kb", AdminSource.FACTS),
            org.assertj.core.groups.Tuple.tuple("Chờ", null, null));
    assertThat(t.turns().get(1).provider()).isEqualTo("gemini");
  }

  @Test
  void an_unknown_reading_is_not_found() {
    UUID id = UUID.randomUUID();
    assertThatThrownBy(() -> admin.thread(id, ADMIN)).isInstanceOf(QaNotFoundException.class);
    assertThatThrownBy(() -> admin.review(id, Rating.GOOD, null, ADMIN))
        .isInstanceOf(QaNotFoundException.class);
  }

  @Test
  void review_trims_the_note_and_checks_its_length_and_the_rating() {
    UUID id = reading(NOW, AdminSource.LLM, AdminKind.PAID, "Hỏi", "Đáp");

    Review saved = admin.review(id, Rating.GOOD, "  hay  ", ADMIN);
    assertThat(saved).isEqualTo(new Review(Rating.GOOD, "hay", NOW));
    assertThat(port.reviews.get(id)).isEqualTo(saved);
    assertThat(admin.review(id, Rating.BAD, "   ", ADMIN).note()).isNull();
    assertThat(admin.review(id, Rating.BAD, "x".repeat(1000), ADMIN).note()).hasSize(1000);

    assertThatThrownBy(() -> admin.review(id, Rating.BAD, "x".repeat(1001), ADMIN))
        .extracting(e -> ((QaInvalidRequestException) e).field())
        .isEqualTo("note");
    assertThatThrownBy(() -> admin.review(id, null, null, ADMIN))
        .extracting(e -> ((QaInvalidRequestException) e).field())
        .isEqualTo("rating");
  }

  @Test
  void stats_cover_today_and_seven_days_with_every_source_and_the_refusal_rate() {
    AdminStats s = admin.stats();

    assertThat(port.windows.get(0))
        .containsExactly(
            Instant.parse("2026-12-09T17:00:00Z"), Instant.parse("2026-12-10T17:00:00Z"));
    assertThat(port.windows.get(1)).containsExactly(NOW.minusSeconds(7L * 86_400), NOW);
    assertThat(s.today().total()).isEqualTo(4);
    assertThat(s.today().refusalRate()).isEqualTo(0.25);
    assertThat(s.today().bySource()).hasSize(AdminSource.values().length);
    assertThat(s.today().bySource().get(AdminSource.FAILED)).isZero();
    assertThat(s.week().avgLatencyMs()).isEqualTo(1200L);
    assertThat(s.week().p95LatencyMs()).isEqualTo(4000L);

    port.window = new AdminWindowRow(Map.of(), null, null);
    assertThat(admin.stats().today().refusalRate()).isZero();
  }
}
