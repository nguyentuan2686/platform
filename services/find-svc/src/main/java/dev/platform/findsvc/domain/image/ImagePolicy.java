package dev.platform.findsvc.domain.image;

/** The limits on post images; they are product rules, shared by the service and the processor. */
public final class ImagePolicy {

  public static final int MAX_PER_POST = 4;
  public static final int MAX_INPUT_BYTES = 10 * 1024 * 1024;

  /**
   * Pixels above this are refused before decoding (decompression bombs); larger ones are decoded
   * subsampled.
   */
  public static final long MAX_INPUT_PIXELS = 40_000_000L;

  /** WebP is held to a lower cap: its reader is not trusted to honour source subsampling. */
  public static final long MAX_WEBP_PIXELS = 16_000_000L;

  public static final int MAX_LONG_EDGE = 1280;
  public static final int MAX_OUTPUT_BYTES = 300 * 1024;

  private ImagePolicy() {}
}
