package dev.platform.reading.core.application.qa.admin;

import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.core.application.qa.QaNotFoundException;
import dev.platform.reading.core.application.qa.QaTextCipherPort;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The owner's Q&A review: a filtered list with a server-side search over decrypted text, the full
 * thread of one reading, a rating with a note, and a small stats header. Never returns or logs
 * birth data, the chart, a subject or account id of the asker; every read is logged with the
 * admin's account id only ({@code qa admin view reading_id=... admin=...}).
 */
public class QaAdminUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(QaAdminUseCase.class);

  public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
  public static final int DEFAULT_SIZE = 20;
  public static final int MAX_SIZE = 50;
  public static final int PREVIEW_CHARS = 160;
  public static final int MAX_NOTE = 1000;
  public static final int MAX_Q = 200;
  public static final int MAX_DAYS = 92;
  public static final int DEFAULT_DAYS = 7;

  /** Readings decrypted per round trip while searching. */
  public static final int SCAN_CHUNK = 200;

  /** The production scan limit of a search: the newest readings of the window. */
  public static final int SCAN_LIMIT = 2000;

  private static final Pattern TOPIC = Pattern.compile("[A-Za-z]{1,32}");
  private static final Pattern MARKS = Pattern.compile("\\p{M}+");
  private static final Duration WEEK = Duration.ofDays(7);

  private final QaAdminPort port;
  private final QaTextCipherPort cipher;
  private final Clock clock;
  private final int scanLimit;

  public QaAdminUseCase(QaAdminPort port, QaTextCipherPort cipher, Clock clock) {
    this(port, cipher, clock, SCAN_LIMIT);
  }

  QaAdminUseCase(QaAdminPort port, QaTextCipherPort cipher, Clock clock, int scanLimit) {
    this.port = port;
    this.cipher = cipher;
    this.clock = clock;
    this.scanLimit = scanLimit;
  }

  public int scanLimit() {
    return scanLimit;
  }

  public AdminPage list(AdminFilter f, String admin) {
    LocalDate today = LocalDate.now(clock.withZone(VN));
    LocalDate to = f.to() == null ? today : f.to();
    LocalDate from = f.from() == null ? to.minusDays(DEFAULT_DAYS - 1L) : f.from();
    if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
      throw new QaInvalidRequestException("from");
    }
    if (f.topic() != null && !TOPIC.matcher(f.topic()).matches()) {
      throw new QaInvalidRequestException("topic");
    }
    String q = f.q() == null ? "" : f.q().strip();
    if (q.length() > MAX_Q) {
      throw new QaInvalidRequestException("q");
    }
    if (f.page() < 1) {
      throw new QaInvalidRequestException("page");
    }
    int size = f.size() == 0 ? DEFAULT_SIZE : f.size();
    if (size < 1 || size > MAX_SIZE) {
      throw new QaInvalidRequestException("size");
    }
    AdminCriteria c =
        new AdminCriteria(
            from.atStartOfDay(VN).toInstant(),
            to.plusDays(1).atStartOfDay(VN).toInstant(),
            f.topic(),
            f.source(),
            f.kind(),
            f.unanswered());
    int offset = (f.page() - 1) * size;
    AdminPage page =
        q.isEmpty()
            ? sqlPage(c, from, to, f.page(), size, offset)
            : search(c, from, to, q, f.page(), size, offset);
    LOG.info(
        "qa admin list admin={} items={} search={}",
        admin,
        page.items().size(),
        q.isEmpty() ? "none" : "text");
    return page;
  }

  private AdminPage sqlPage(
      AdminCriteria c, LocalDate from, LocalDate to, int page, int size, int offset) {
    List<AdminItem> items = port.find(c, offset, size).stream().map(this::item).toList();
    int total = port.count(c);
    return new AdminPage(items, from, to, page, size, total, offset + items.size() < total, null);
  }

  /** Scans the newest {@code scanLimit} readings of the window, chunk by chunk, for {@code q}. */
  private AdminPage search(
      AdminCriteria c, LocalDate from, LocalDate to, String q, int page, int size, int offset) {
    String needle = fold(q);
    List<AdminRow> matches = new ArrayList<>();
    int scanned = 0;
    boolean truncated = false;
    while (scanned < scanLimit) {
      int want = Math.min(SCAN_CHUNK, scanLimit + 1 - scanned);
      List<AdminRow> chunk = port.find(c, scanned, want);
      if (chunk.size() > scanLimit - scanned) {
        truncated = true;
        chunk = chunk.subList(0, scanLimit - scanned);
      }
      scanned += chunk.size();
      matches.addAll(matching(chunk, needle));
      if (chunk.size() < want || truncated) {
        break;
      }
    }
    List<AdminItem> items =
        matches
            .subList(Math.min(offset, matches.size()), Math.min(offset + size, matches.size()))
            .stream()
            .map(this::item)
            .toList();
    return new AdminPage(
        items,
        from,
        to,
        page,
        size,
        matches.size(),
        offset + items.size() < matches.size(),
        new AdminPage.Search(scanned, scanLimit, truncated));
  }

  private List<AdminRow> matching(List<AdminRow> chunk, String needle) {
    if (chunk.isEmpty()) {
      return List.of();
    }
    Map<UUID, StringBuilder> text = new HashMap<>();
    for (AdminTurnRow t : port.turns(chunk.stream().map(AdminRow::readingId).toList())) {
      StringBuilder sb = text.computeIfAbsent(t.readingId(), k -> new StringBuilder());
      String aad = t.readingId() + ":" + t.seq();
      sb.append(fold(decrypt(aad, t.questionEnc()))).append('\n');
      sb.append(fold(decrypt(aad, t.answerEnc()))).append('\n');
    }
    return chunk.stream()
        .filter(r -> text.containsKey(r.readingId()))
        .filter(r -> text.get(r.readingId()).indexOf(needle) >= 0)
        .toList();
  }

  public AdminThread thread(UUID readingId, String admin) {
    AdminRow r = port.findOne(readingId).orElseThrow(QaNotFoundException::new);
    List<AdminThread.Turn> turns =
        port.turns(List.of(readingId)).stream()
            .map(
                t -> {
                  String aad = t.readingId() + ":" + t.seq();
                  return new AdminThread.Turn(
                      t.seq(),
                      decrypt(aad, t.questionEnc()),
                      decrypt(aad, t.answerEnc()),
                      turnSource(r, t),
                      t.provider(),
                      t.createdAt(),
                      t.answeredAt());
                })
            .toList();
    LOG.info("qa admin view reading_id={} admin={}", readingId, admin);
    return new AdminThread(
        r.readingId(),
        r.createdAt(),
        r.topic(),
        r.kind(),
        r.source(),
        r.status(),
        r.refusalReason(),
        r.promptVersion(),
        turns,
        r.review());
  }

  /** The first turn carries the reading's source; a follow-up's comes from its provider. */
  private static AdminSource turnSource(AdminRow r, AdminTurnRow t) {
    if (t.answerEnc() == null) {
      return null;
    }
    if (t.seq() == 0) {
      return r.source();
    }
    if ("extractive".equals(t.provider())) {
      return AdminSource.EXTRACTIVE;
    }
    return "facts".equals(t.provider()) ? AdminSource.FACTS : AdminSource.LLM;
  }

  public Review review(UUID readingId, Rating rating, String note, String admin) {
    if (rating == null) {
      throw new QaInvalidRequestException("rating");
    }
    String n = note == null || note.isBlank() ? null : note.strip();
    if (n != null && n.length() > MAX_NOTE) {
      throw new QaInvalidRequestException("note");
    }
    Instant now = clock.instant();
    if (!port.saveReview(readingId, rating, n, now)) {
      throw new QaNotFoundException();
    }
    LOG.info("qa admin review reading_id={} admin={} rating={}", readingId, admin, rating.wire());
    return new Review(rating, n, now);
  }

  public AdminStats stats() {
    Instant now = clock.instant();
    LocalDate today = LocalDate.ofInstant(now, VN);
    return new AdminStats(
        window(today.atStartOfDay(VN).toInstant(), today.plusDays(1).atStartOfDay(VN).toInstant()),
        window(now.minus(WEEK), now));
  }

  private AdminStats.Window window(Instant from, Instant to) {
    AdminWindowRow row = port.window(from, to);
    Map<AdminSource, Integer> counts = new EnumMap<>(AdminSource.class);
    int total = 0;
    for (AdminSource s : AdminSource.values()) {
      int n = row.bySource().getOrDefault(s, 0);
      counts.put(s, n);
      total += n;
    }
    double refusalRate = total == 0 ? 0 : (double) counts.get(AdminSource.REFUSED) / total;
    return new AdminStats.Window(
        counts, total, refusalRate, row.avgLatencyMs(), row.p95LatencyMs());
  }

  private AdminItem item(AdminRow r) {
    String first = decrypt(r.readingId() + ":0", r.firstQuestionEnc());
    if (first != null && first.length() > PREVIEW_CHARS) {
      first = first.substring(0, PREVIEW_CHARS) + "…";
    }
    return new AdminItem(
        r.readingId(),
        r.createdAt(),
        r.topic(),
        r.kind(),
        r.source(),
        r.provider(),
        r.turns(),
        first,
        r.review() == null ? null : r.review().rating());
  }

  /** Null for no data; null (logged with the reading's AAD and the error class) when unreadable. */
  private String decrypt(String aad, byte[] data) {
    if (data == null) {
      return null;
    }
    try {
      return cipher.decrypt(aad, data);
    } catch (RuntimeException e) {
      LOG.warn("qa admin cannot decrypt message={} error={}", aad, e.getClass().getSimpleName());
      return null;
    }
  }

  /** Lower case without accents (đ becomes d), so "tinh duyen" finds "Tình duyên". */
  static String fold(String s) {
    if (s == null) {
      return "";
    }
    String lower = s.toLowerCase(Locale.ROOT).replace('đ', 'd');
    return MARKS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD)).replaceAll("");
  }
}
