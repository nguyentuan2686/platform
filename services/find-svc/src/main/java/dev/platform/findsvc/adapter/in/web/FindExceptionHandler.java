package dev.platform.findsvc.adapter.in.web;

import dev.platform.findsvc.application.port.AccountRequired;
import dev.platform.findsvc.application.port.IdentityUnavailable;
import dev.platform.findsvc.domain.profile.ProfileRejected;
import dev.platform.starter.web.PlatformProblemHandler;
import java.net.URI;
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

  private ResponseEntity<Object> respond(HttpStatus status, String reason, WebRequest request)
      throws Exception {
    ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, reason);
    detail.setType(URI.create("urn:problem:" + reason.replace('_', '-')));
    detail.setProperty("reason", reason);
    return platform.handleException(new ErrorResponseException(status, detail, null), request);
  }
}
