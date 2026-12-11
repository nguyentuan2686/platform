package dev.platform.findsvc.adapter.in.web;

import org.springframework.http.HttpStatus;

/** A request refused with a machine-readable {@code reason} next to the HTTP status. */
public class FindProblem extends RuntimeException {

  private final HttpStatus status;
  private final String reason;

  public FindProblem(HttpStatus status, String reason) {
    super(reason);
    this.status = status;
    this.reason = reason;
  }

  public HttpStatus status() {
    return status;
  }

  public String reason() {
    return reason;
  }
}
