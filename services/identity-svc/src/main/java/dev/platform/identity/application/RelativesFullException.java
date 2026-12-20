package dev.platform.identity.application;

/** The account already has the most relatives it may save. */
public class RelativesFullException extends RuntimeException {

  public RelativesFullException() {
    super("Relatives full");
  }
}
