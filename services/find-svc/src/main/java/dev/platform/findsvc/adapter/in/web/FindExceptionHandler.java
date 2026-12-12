package dev.platform.findsvc.adapter.in.web;

import dev.platform.findsvc.application.PostRefused;
import dev.platform.findsvc.application.port.AccountRequired;
import dev.platform.findsvc.application.port.IdentityUnavailable;
import dev.platform.findsvc.application.port.ImageRejected;
import dev.platform.findsvc.domain.post.PostRejected;
import dev.platform.findsvc.domain.profile.ProfileRejected;
import dev.platform.starter.web.PlatformProblemHandler;
import java.net.URI;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Find problems, handed to the platform handler so trace_id and the problem shape match. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FindExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(FindExceptionHandler.class);

  private final PlatformProblemHandler platform;

  FindExceptionHandler(PlatformProblemHandler platform) {
    this.platform = platform;
  }

  @ExceptionHandler(FindProblem.class)
  ResponseEntity<Object> problem(FindProblem ex, WebRequest request) throws Exception {
    return respond(ex.status(), ex.reason(), request);
  }

  @ExceptionHandler(ProfileRejected.class)
  ResponseEntity<Object> rejected(ProfileRejected ex, WebRequest request) throws Exception {
    return respond(HttpStatus.BAD_REQUEST, ex.reason(), request);
  }

  @ExceptionHandler(AccountRequired.class)
  ResponseEntity<Object> accountRequired(AccountRequired ex, WebRequest request) throws Exception {
    return respond(HttpStatus.FORBIDDEN, "account_required", request);
  }

  @ExceptionHandler(IdentityUnavailable.class)
  ResponseEntity<Object> identityUnavailable(IdentityUnavailable ex, WebRequest request)
      throws Exception {
    log.warn("identity-svc unavailable: {}", ex.getMessage(), ex);
    return respond(HttpStatus.SERVICE_UNAVAILABLE, "identity_unavailable", request);
  }

  @ExceptionHandler(PostRejected.class)
  ResponseEntity<Object> postRejected(PostRejected ex, WebRequest request) throws Exception {
    var errors =
        ex.errors().stream().map(e -> Map.of("field", e.field(), "reason", e.reason())).toList();
    return respond(HttpStatus.BAD_REQUEST, ex.reason(), Map.of("errors", errors), request);
  }

  @ExceptionHandler(ImageRejected.class)
  ResponseEntity<Object> imageRejected(ImageRejected ex, WebRequest request) throws Exception {
    var status =
        switch (ex.reason()) {
          case "too_large" -> HttpStatus.CONTENT_TOO_LARGE;
          case "unsupported_type" -> HttpStatus.UNSUPPORTED_MEDIA_TYPE;
          default -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    return respond(status, ex.reason(), request);
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  ResponseEntity<Object> uploadTooLarge(MaxUploadSizeExceededException ex, WebRequest request)
      throws Exception {
    return respond(HttpStatus.CONTENT_TOO_LARGE, "too_large", request);
  }

  @ExceptionHandler(PostRefused.class)
  ResponseEntity<Object> postRefused(PostRefused ex, WebRequest request) throws Exception {
    var status =
        switch (ex.kind()) {
          case NOT_FOUND -> HttpStatus.NOT_FOUND;
          case FORBIDDEN -> HttpStatus.FORBIDDEN;
          case CONFLICT -> HttpStatus.CONFLICT;
          case UNPROCESSABLE -> HttpStatus.UNPROCESSABLE_CONTENT;
          case RATE_LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
        };
    return respond(status, ex.reason(), request);
  }

  private ResponseEntity<Object> respond(HttpStatus status, String reason, WebRequest request)
      throws Exception {
    return respond(status, reason, Map.of(), request);
  }

  private ResponseEntity<Object> respond(
      HttpStatus status, String reason, Map<String, Object> extra, WebRequest request)
      throws Exception {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, reason);
    detail.setType(URI.create("urn:problem:" + reason.replace('_', '-')));
    detail.setProperty("reason", reason);
    extra.forEach(detail::setProperty);
    return platform.handleException(new ErrorResponseException(status, detail, null), request);
  }
}
