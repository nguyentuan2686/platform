package dev.platform.reading.tuvi.adapter.in.web;

import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.core.application.qa.QaNotFoundException;
import dev.platform.reading.core.application.qa.admin.AdminFilter;
import dev.platform.reading.core.application.qa.admin.AdminKind;
import dev.platform.reading.core.application.qa.admin.AdminSource;
import dev.platform.reading.core.application.qa.admin.QaAdminUseCase;
import dev.platform.reading.core.application.qa.admin.Rating;
import dev.platform.reading.tuvi.adapter.in.web.QaAdminResponses.ListBody;
import dev.platform.reading.tuvi.adapter.in.web.QaAdminResponses.ReviewBody;
import dev.platform.reading.tuvi.adapter.in.web.QaAdminResponses.ReviewRequest;
import dev.platform.reading.tuvi.adapter.in.web.QaAdminResponses.StatsBody;
import dev.platform.reading.tuvi.adapter.in.web.QaAdminResponses.ThreadBody;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The owner's Q&A review for the web admin page. Needs {@code X-Internal-Token} (platform filter)
 * and {@code X-Admin-Token} ({@link AdminTokenFilter}); {@code X-Admin-Account} names the admin's
 * account for the audit log. Answers never carry birth data, the chart or who asked.
 */
@RestController
public class QaAdminController {

  static final String ADMIN_HEADER = "X-Admin-Account";
  private static final Pattern ADMIN_ID = Pattern.compile("[A-Za-z0-9-]{1,64}");

  /** The only {@code status} filter: readings now PENDING, RETRYING, FAILED or REFUND_PENDING. */
  static final String UNANSWERED = "unanswered";

  private final QaAdminUseCase admin;

  public QaAdminController(QaAdminUseCase admin) {
    this.admin = admin;
  }

  @GetMapping("/tuvi/admin/qa")
  ListBody list(
      @RequestHeader(value = ADMIN_HEADER, required = false) String adminId,
      @RequestParam(value = "from", required = false) String from,
      @RequestParam(value = "to", required = false) String to,
      @RequestParam(value = "topic", required = false) String topic,
      @RequestParam(value = "source", required = false) String source,
      @RequestParam(value = "kind", required = false) String kind,
      @RequestParam(value = "q", required = false) String q,
      @RequestParam(value = "page", required = false) String page,
      @RequestParam(value = "size", required = false) String size,
      @RequestParam(value = "status", required = false) String status) {
    String who = adminId(adminId);
    if (!blank(status) && !UNANSWERED.equals(status)) {
      throw new QaInvalidRequestException("status");
    }
    AdminFilter filter =
        new AdminFilter(
            date(from, "from"),
            date(to, "to"),
            blank(topic) ? null : topic,
            blank(source) ? null : parsed(AdminSource.fromWire(source), "source"),
            blank(kind) ? null : parsed(AdminKind.fromWire(kind), "kind"),
            q,
            number(page, 1, "page"),
            number(size, 0, "size"),
            UNANSWERED.equals(status));
    return ListBody.from(admin.list(filter, who));
  }

  @GetMapping("/tuvi/admin/qa/stats")
  StatsBody stats(@RequestHeader(value = ADMIN_HEADER, required = false) String adminId) {
    adminId(adminId);
    return StatsBody.from(admin.stats());
  }

  @GetMapping("/tuvi/admin/qa/{id}")
  ThreadBody thread(
      @RequestHeader(value = ADMIN_HEADER, required = false) String adminId,
      @PathVariable("id") String id) {
    String who = adminId(adminId);
    return ThreadBody.from(admin.thread(readingId(id), who));
  }

  @PutMapping("/tuvi/admin/qa/{id}/review")
  ReviewBody review(
      @RequestHeader(value = ADMIN_HEADER, required = false) String adminId,
      @PathVariable("id") String id,
      @RequestBody ReviewRequest body) {
    String who = adminId(adminId);
    UUID readingId = readingId(id);
    Rating rating = parsed(Rating.fromWire(body.rating()), "rating");
    return ReviewBody.from(admin.review(readingId, rating, body.note(), who));
  }

  static String adminId(String raw) {
    if (raw == null || !ADMIN_ID.matcher(raw).matches()) {
      throw new QaInvalidRequestException("admin_account");
    }
    return raw;
  }

  /** A malformed id cannot name a reading: 404, as for an unknown one. */
  private static UUID readingId(String raw) {
    try {
      return UUID.fromString(raw);
    } catch (IllegalArgumentException e) {
      throw new QaNotFoundException();
    }
  }

  private static boolean blank(String s) {
    return s == null || s.isBlank();
  }

  private static <T> T parsed(T value, String field) {
    if (value == null) {
      throw new QaInvalidRequestException(field);
    }
    return value;
  }

  private static LocalDate date(String raw, String field) {
    if (blank(raw)) {
      return null;
    }
    try {
      return LocalDate.parse(raw);
    } catch (DateTimeException e) {
      throw new QaInvalidRequestException(field);
    }
  }

  private static int number(String raw, int dflt, String field) {
    if (blank(raw)) {
      return dflt;
    }
    if (!raw.matches("\\d{1,4}")) {
      throw new QaInvalidRequestException(field);
    }
    return Integer.parseInt(raw);
  }
}
