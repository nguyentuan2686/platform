package dev.platform.readingastro.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.platform.reading.core.application.qa.AccountRequiredException;
import dev.platform.reading.core.application.qa.AskCommand;
import dev.platform.reading.core.application.qa.FollowUpCommand;
import dev.platform.reading.core.application.qa.FreeQuota;
import dev.platform.reading.core.application.qa.QaConflictException;
import dev.platform.reading.core.application.qa.QaInvalidRequestException;
import dev.platform.reading.core.application.qa.QaKind;
import dev.platform.reading.core.application.qa.QaMergeUseCase;
import dev.platform.reading.core.application.qa.QaNotFoundException;
import dev.platform.reading.core.application.qa.QaPipeline;
import dev.platform.reading.core.application.qa.ReadingDetail;
import dev.platform.reading.core.application.qa.ReadingSummary;
import dev.platform.reading.core.application.qa.UnauthenticatedException;
import dev.platform.readingastro.application.ReadingSources.Failure;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(name = "qa.enabled", havingValue = "true")
class AstroQaController {
  private static final String READINGS = "/astro/qa/readings";
  private final QaPipeline<?> qa;
  private final QaMergeUseCase merge;
  private final AstroQaSseWriter sse;

  AstroQaController(
      QaPipeline<?> qa,
      QaMergeUseCase merge,
      @Qualifier("astroQaExecutor") Executor executor,
      @Value("${qa.stream-timeout:PT90S}") Duration streamTimeout) {
    this.qa = qa;
    this.merge = merge;
    this.sse = new AstroQaSseWriter(qa, executor, streamTimeout);
  }

  @PostMapping(value = READINGS, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter ask(
      @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String auth,
      @RequestBody JsonNode request) {
    return call(
        () -> {
          String bearer = bearer(auth);
          fields(request, Set.of("reading_id", "kind", "topic", "question", "lang"));
          QaKind kind;
          try {
            kind = QaKind.valueOf(required(request, "kind"));
          } catch (IllegalArgumentException failure) {
            throw new QaInvalidRequestException("kind");
          }
          return sse.stream(
              qa.prepare(
                  new AskCommand(
                      bearer,
                      uuid(required(request, "reading_id"), "reading_id"),
                      kind,
                      required(request, "topic"),
                      required(request, "question"),
                      required(request, "lang"))));
        });
  }

  @PostMapping(value = READINGS + "/{id}/follow-ups", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter followUp(
      @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String auth,
      @PathVariable String id,
      @RequestBody JsonNode request) {
    return call(
        () -> {
          String bearer = bearer(auth);
          fields(request, Set.of("message_id", "question"));
          return sse.stream(
              qa.prepareFollowUp(
                  new FollowUpCommand(
                      bearer,
                      readingId(id),
                      uuid(required(request, "message_id"), "message_id"),
                      required(request, "question"),
                      "vi")));
        });
  }

  @GetMapping(READINGS)
  History list(@RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String auth) {
    return call(() -> new History(qa.list(bearer(auth)).stream().map(Summary::new).toList()));
  }

  @GetMapping(READINGS + "/{id}")
  Detail get(
      @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String auth,
      @PathVariable String id) {
    return call(() -> new Detail(qa.get(bearer(auth), readingId(id))));
  }

  @DeleteMapping(READINGS)
  ResponseEntity<Void> deleteAll(
      @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String auth) {
    return call(
        () -> {
          qa.deleteAll(bearer(auth));
          return ResponseEntity.noContent().build();
        });
  }

  @GetMapping("/astro/qa/free-quota")
  FreeQuota freeQuota(
      @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String auth) {
    return call(() -> qa.freeQuota(bearer(auth)));
  }

  @PostMapping("/internal/qa/merge")
  MergeResult merge(@RequestBody JsonNode request) {
    return call(
        () -> {
          fields(request, Set.of("guest_id", "account_id"));
          return new MergeResult(
              merge.merge(
                  uuid(required(request, "guest_id"), "guest_id"),
                  uuid(required(request, "account_id"), "account_id")));
        });
  }

  private static void fields(JsonNode request, Set<String> allowed) {
    if (!request.isObject() || !allowed.containsAll(request.propertyNames())) {
      throw new QaInvalidRequestException("body");
    }
  }

  private static String required(JsonNode request, String field) {
    var value = request.path(field);
    if (!value.isString() || value.asString().isBlank()) {
      throw new QaInvalidRequestException(field);
    }
    return value.asString();
  }

  private static String bearer(String authorization) {
    if (authorization == null || !authorization.matches("(?i:Bearer) [A-Za-z0-9._~+/-]+=*")) {
      throw new UnauthenticatedException();
    }
    return authorization.substring(7);
  }

  private static UUID uuid(String value, String field) {
    try {
      UUID id = UUID.fromString(value);
      if (id.toString().equalsIgnoreCase(value)) {
        return id;
      }
    } catch (IllegalArgumentException ignored) {
      // Report the field without echoing the supplied value.
    }
    throw new QaInvalidRequestException(field);
  }

  private static UUID readingId(String value) {
    try {
      return uuid(value, "reading_id");
    } catch (QaInvalidRequestException ignored) {
      throw new QaNotFoundException();
    }
  }

  private static <T> T call(Supplier<T> operation) {
    try {
      return operation.get();
    } catch (QaInvalidRequestException failure) {
      var response = new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Q&A request");
      response
          .getBody()
          .setProperty("errors", List.of(new FieldError(failure.field(), "Invalid field")));
      throw response;
    } catch (UnauthenticatedException failure) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
    } catch (AccountRequiredException failure) {
      throw reason(HttpStatus.FORBIDDEN, "An account is required", "account_required");
    } catch (QaConflictException failure) {
      throw reason(HttpStatus.CONFLICT, "The request conflicts", failure.reason());
    } catch (QaNotFoundException failure) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Reading not found");
    } catch (Failure failure) {
      throw switch (failure.kind()) {
        case MISSING_PROFILE ->
            reason(HttpStatus.CONFLICT, "Save an astrology birth profile first", "no_profile");
        case UNAUTHORIZED ->
            new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        case INVALID_INPUT ->
            new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "The saved profile could not be used");
        case UNAVAILABLE ->
            new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE, "Reading upstream unavailable");
      };
    } catch (DataAccessException failure) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Reading history unavailable");
    }
  }

  private static ResponseStatusException reason(HttpStatus status, String text, String reason) {
    var exception = new ResponseStatusException(status, text);
    exception.getBody().setProperty("reason", reason);
    return exception;
  }

  record FieldError(String field, String message) {}

  record MergeResult(int moved) {}

  record History(List<Summary> readings) {}

  record Summary(
      @JsonProperty("reading_id") UUID readingId,
      String kind,
      String topic,
      String status,
      @JsonProperty("created_at") Instant createdAt,
      @JsonProperty("follow_ups_left") int followUpsLeft) {
    Summary(ReadingSummary row) {
      this(
          row.readingId(),
          row.kind().name(),
          row.topicKey(),
          row.status().name(),
          row.createdAt(),
          row.followUpsLeft());
    }
  }

  @JsonInclude(JsonInclude.Include.ALWAYS)
  record Detail(
      @JsonProperty("reading_id") UUID readingId,
      String kind,
      String topic,
      String status,
      @JsonProperty("created_at") Instant createdAt,
      @JsonProperty("retry_until") Instant retryUntil,
      @JsonProperty("follow_ups_left") int followUpsLeft,
      String notice,
      String disclaimer,
      List<Message> messages,
      @JsonProperty("answer_source") String answerSource) {
    Detail(ReadingDetail row) {
      this(
          row.readingId(),
          row.kind().name(),
          row.topicKey(),
          row.status().name(),
          row.createdAt(),
          row.retryUntil(),
          row.followUpsLeft(),
          row.notice(),
          row.disclaimer(),
          row.messages().stream().map(Message::new).toList(),
          row.answerSource() == null ? null : row.answerSource().wire());
    }
  }

  @JsonInclude(JsonInclude.Include.ALWAYS)
  record Message(
      int seq, String question, String answer, @JsonProperty("created_at") Instant createdAt) {
    Message(ReadingDetail.Message row) {
      this(row.seq(), row.question(), row.answer(), row.createdAt());
    }

    @Override
    public String toString() {
      return "Message[seq=" + seq + "]";
    }
  }
}
