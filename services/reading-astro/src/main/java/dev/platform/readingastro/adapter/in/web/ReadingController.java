package dev.platform.readingastro.adapter.in.web;

import dev.platform.readingastro.application.ReadingService;
import dev.platform.readingastro.application.ReadingService.BasicReading;
import dev.platform.readingastro.application.ReadingService.TodayReading;
import dev.platform.readingastro.application.ReadingSources.Charts;
import dev.platform.readingastro.application.ReadingSources.Failure;
import dev.platform.readingastro.application.ReadingSources.Profiles;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@RestController
class ReadingController {
  private static final Logger LOG = LoggerFactory.getLogger(ReadingController.class);
  private static final Set<String> VIEWER_ZONES = ZoneId.getAvailableZoneIds();

  private final ReadingService reading;
  private final Profiles profiles;
  private final Charts charts;

  ReadingController(ReadingService reading, Profiles profiles, Charts charts) {
    this.reading = reading;
    this.profiles = profiles;
    this.charts = charts;
  }

  @PostMapping("/astro/readings/basic")
  BasicReading basic(
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestBody JsonNode request) {
    requireBearer(authorization);
    validate(request, 1);
    try {
      return reading.basic(charts.natal(profiles.load(authorization)));
    } catch (Failure failure) {
      throw problem(failure);
    } catch (DataAccessException failure) {
      throw knowledgeUnavailable();
    }
  }

  @PostMapping("/astro/readings/today")
  TodayReading today(
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestBody JsonNode request) {
    requireBearer(authorization);
    validate(request, 3);
    String zone = request.path("viewerZone").asString("");
    if (!request.path("viewerZone").isString() || !VIEWER_ZONES.contains(zone)) {
      throw invalid("viewerZone must be an IANA timezone");
    }
    LocalDate date = date(request.path("date"));
    try {
      return reading.today(date, zone, charts.transits(profiles.load(authorization), date, zone));
    } catch (Failure failure) {
      throw problem(failure);
    } catch (DataAccessException failure) {
      throw knowledgeUnavailable();
    }
  }

  private static LocalDate date(JsonNode field) {
    String value = field.asString("");
    if (!field.isString() || !value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
      throw invalid("date must use YYYY-MM-DD");
    }
    try {
      LocalDate date = LocalDate.parse(value);
      if (date.getYear() < 1900 || date.getYear() > 2100) {
        throw invalid("date must fall in the years 1900–2100");
      }
      return date;
    } catch (DateTimeParseException failure) {
      throw invalid("date must exist on the calendar");
    }
  }

  private static void validate(JsonNode request, int fields) {
    if (!request.isObject()
        || request.size() != fields
        || !request.path("lang").isString()
        || !request.path("lang").asString().equals("vi")) {
      throw invalid("Invalid request fields or unsupported language");
    }
  }

  private static void requireBearer(String value) {
    if (value == null || !value.matches("(?i:Bearer) [A-Za-z0-9._~+/-]+=*")) {
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "Missing or invalid astrology session");
    }
  }

  private static ResponseStatusException invalid(String text) {
    return new ResponseStatusException(HttpStatus.BAD_REQUEST, text);
  }

  private static ResponseStatusException problem(Failure failure) {
    return switch (failure.kind()) {
      case UNAUTHORIZED ->
          new ResponseStatusException(
              HttpStatus.UNAUTHORIZED, "Missing or invalid astrology session");
      case MISSING_PROFILE ->
          new ResponseStatusException(HttpStatus.CONFLICT, "Save an astrology birth profile first");
      case INVALID_INPUT ->
          invalid("The saved profile or the requested date and timezone could not be used");
      case UNAVAILABLE -> {
        LOG.warn("Reading upstream unavailable or returned invalid data");
        yield new ResponseStatusException(
            HttpStatus.SERVICE_UNAVAILABLE, "Reading upstream unavailable");
      }
    };
  }

  private static ResponseStatusException knowledgeUnavailable() {
    LOG.warn("Reading knowledge database unavailable");
    return new ResponseStatusException(
        HttpStatus.SERVICE_UNAVAILABLE, "Reading knowledge unavailable");
  }
}
