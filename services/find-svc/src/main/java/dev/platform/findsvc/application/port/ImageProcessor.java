package dev.platform.findsvc.application.port;

/** Turns an upload into the stored form, or refuses it. */
public interface ImageProcessor {

  /** Sniffs, orients, strips metadata, resizes and re-encodes; throws {@link ImageRejected}. */
  ProcessedImage process(byte[] input);
}
