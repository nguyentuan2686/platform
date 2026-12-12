package dev.platform.findsvc.domain.post;

import java.util.List;

/**
 * A post that may not be saved as submitted. {@code errors} lists every problem as a snake_case
 * field path and a machine-readable reason; {@link #reason()} is the first one. Messages never
 * carry submitted values.
 */
public class PostRejected extends RuntimeException {

  private final List<Error> errors;

  public PostRejected(List<Error> errors) {
    super(describe(errors));
    if (errors.isEmpty()) {
      throw new IllegalArgumentException("a rejection needs at least one error");
    }
    this.errors = List.copyOf(errors);
  }

  public PostRejected(String field, String reason) {
    this(List.of(new Error(field, reason)));
  }

  public List<Error> errors() {
    return errors;
  }

  public String reason() {
    return errors.getFirst().reason();
  }

  private static String describe(List<Error> errors) {
    var sb = new StringBuilder("post rejected:");
    errors.forEach(e -> sb.append(' ').append(e.field()).append('=').append(e.reason()));
    return sb.toString();
  }

  public record Error(String field, String reason) {}
}
