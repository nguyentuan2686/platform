package dev.platform.identity.domain;

/** The relative has been asked about, so its relation can no longer change or be deleted. */
public class RelativeLockedException extends RuntimeException {

  public RelativeLockedException() {
    super("Relative is locked");
  }
}
