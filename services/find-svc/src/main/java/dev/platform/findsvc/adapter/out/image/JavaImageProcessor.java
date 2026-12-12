package dev.platform.findsvc.adapter.out.image;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.ExifIFD0Directory;
import dev.platform.findsvc.application.port.ImageProcessor;
import dev.platform.findsvc.application.port.ImageRejected;
import dev.platform.findsvc.application.port.ProcessedImage;
import dev.platform.findsvc.domain.image.ImagePolicy;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pure-Java image pipeline: ImageIO decoding, the EXIF orientation read by {@code
 * com.drewnoakes:metadata-extractor} (Apache-2.0), then a fresh JPEG encode of the pixels only, so
 * no EXIF, GPS, XMP or ICC data can survive.
 *
 * <p>EXIF orientation is applied for JPEG input only (PNG and WebP are taken as upright).
 *
 * <p>Accepted by magic bytes: JPEG, PNG and WebP. WebP is decoded by the TwelveMonkeys {@code
 * imageio-webp} plugin (BSD-3-Clause, pure Java, no native code), which registers itself with
 * ImageIO. The output is a JPEG whose long edge is at most 1280 px and which is at most 300 KB:
 * quality steps down from 0.85, and if that is not enough the picture shrinks by a fifth and the
 * quality ladder restarts. Pictures above 40 million pixels are refused before decoding; larger
 * JPEG and PNG are decoded subsampled by the standard readers, while WebP, whose reader is not
 * known to honour subsampling, is refused above 16 million pixels.
 */
public class JavaImageProcessor implements ImageProcessor {

  private static final Logger log = LoggerFactory.getLogger(JavaImageProcessor.class);

  private static final float[] QUALITIES = {0.85f, 0.75f, 0.65f, 0.55f, 0.45f, 0.35f};
  private static final int MIN_EDGE = 64;

  @Override
  public ProcessedImage process(byte[] input) {
    if (input.length > ImagePolicy.MAX_INPUT_BYTES) {
      throw new ImageRejected("too_large");
    }
    var type = sniff(input);
    if (type == null) {
      throw new ImageRejected("unsupported_type");
    }
    try {
      var decoded = decode(input, type);
      var scaled = fit(decoded, ImagePolicy.MAX_LONG_EDGE);
      var oriented = orient(scaled, type == Type.JPEG ? orientation(input) : 1);
      return encode(oriented);
    } catch (ImageRejected rejected) {
      throw rejected;
    } catch (IOException | RuntimeException e) {
      log.debug("image not decodable: {}", e.toString());
      throw new ImageRejected("unreadable");
    }
  }

  private enum Type {
    JPEG,
    PNG,
    WEBP
  }

  private static Type sniff(byte[] b) {
    if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
      return Type.JPEG;
    }
    if (b.length >= 8
        && (b[0] & 0xFF) == 0x89
        && b[1] == 'P'
        && b[2] == 'N'
        && b[3] == 'G'
        && b[4] == 0x0D
        && b[5] == 0x0A
        && b[6] == 0x1A
        && b[7] == 0x0A) {
      return Type.PNG;
    }
    if (b.length >= 12
        && b[0] == 'R'
        && b[1] == 'I'
        && b[2] == 'F'
        && b[3] == 'F'
        && b[8] == 'W'
        && b[9] == 'E'
        && b[10] == 'B'
        && b[11] == 'P') {
      return Type.WEBP;
    }
    return null;
  }

  /** Decodes to opaque RGB (transparency becomes white); very large pictures are subsampled. */
  private static BufferedImage decode(byte[] input, Type type) throws IOException {
    try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
      var readers = ImageIO.getImageReaders(stream);
      if (!readers.hasNext()) {
        throw new ImageRejected("unreadable");
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(stream, true, true);
        long width = reader.getWidth(0);
        long height = reader.getHeight(0);
        if (width <= 0
            || height <= 0
            || width * height > ImagePolicy.MAX_INPUT_PIXELS
            || (type == Type.WEBP && width * height > ImagePolicy.MAX_WEBP_PIXELS)) {
          throw new ImageRejected("too_large");
        }
        var param = reader.getDefaultReadParam();
        int step = (int) Math.max(1, Math.max(width, height) / (2L * ImagePolicy.MAX_LONG_EDGE));
        if (step > 1) {
          param.setSourceSubsampling(step, step, 0, 0);
        }
        var image = reader.read(0, param);
        return opaque(image);
      } finally {
        reader.dispose();
      }
    }
  }

  private static BufferedImage opaque(BufferedImage image) {
    var rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
    var g = rgb.createGraphics();
    try {
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
      g.drawImage(image, 0, 0, null);
    } finally {
      g.dispose();
    }
    return rgb;
  }

  /** EXIF orientation 1..8; 1 when the file has none or its metadata cannot be read. */
  private static int orientation(byte[] jpeg) {
    try {
      var metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(jpeg));
      var exif = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
      if (exif != null && exif.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
        int value = exif.getInt(ExifIFD0Directory.TAG_ORIENTATION);
        return value >= 1 && value <= 8 ? value : 1;
      }
    } catch (Exception e) {
      // Broken metadata must not block an upload: the pixels are still good, upright is assumed.
      log.debug("exif orientation unreadable: {}", e.toString());
    }
    return 1;
  }

  /** Scales down so the long edge is at most {@code max}; never up. */
  private static BufferedImage fit(BufferedImage image, int max) {
    int w = image.getWidth();
    int h = image.getHeight();
    int longEdge = Math.max(w, h);
    if (longEdge <= max) {
      return image;
    }
    double scale = (double) max / longEdge;
    return resize(
        image, Math.max(1, (int) Math.round(w * scale)), Math.max(1, (int) Math.round(h * scale)));
  }

  /** Halves repeatedly, then a last bicubic step, which keeps photographs sharp. */
  private static BufferedImage resize(BufferedImage image, int width, int height) {
    var current = image;
    while (current.getWidth() > width * 2 || current.getHeight() > height * 2) {
      current =
          draw(
              current,
              Math.max(width, current.getWidth() / 2),
              Math.max(height, current.getHeight() / 2));
    }
    return draw(current, width, height);
  }

  private static BufferedImage draw(BufferedImage src, int width, int height) {
    var out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    var g = out.createGraphics();
    try {
      g.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      g.drawImage(src, 0, 0, width, height, null);
    } finally {
      g.dispose();
    }
    return out;
  }

  /** Applies EXIF orientation: the returned pixels are what a viewer would show. */
  private static BufferedImage orient(BufferedImage src, int orientation) {
    if (orientation == 1) {
      return src;
    }
    int w = src.getWidth();
    int h = src.getHeight();
    boolean swap = orientation >= 5;
    // AffineTransform(m00, m10, m01, m11, m02, m12): x' = m00 x + m01 y + m02, y' = m10 x + ...
    var t =
        switch (orientation) {
          case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
          case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
          case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
          case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
          case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
          case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
          default -> new AffineTransform(0, -1, 1, 0, 0, w);
        };
    var out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
    var g = out.createGraphics();
    try {
      g.drawImage(src, t, null);
    } finally {
      g.dispose();
    }
    return out;
  }

  private static ProcessedImage encode(BufferedImage image) throws IOException {
    var current = image;
    while (true) {
      for (float quality : QUALITIES) {
        var jpeg = jpeg(current, quality);
        if (jpeg.length <= ImagePolicy.MAX_OUTPUT_BYTES) {
          return new ProcessedImage(jpeg, current.getWidth(), current.getHeight());
        }
      }
      int w = (int) Math.round(current.getWidth() * 0.8);
      int h = (int) Math.round(current.getHeight() * 0.8);
      if (Math.min(w, h) < MIN_EDGE) {
        throw new ImageRejected("too_large");
      }
      current = draw(current, w, h);
    }
  }

  private static byte[] jpeg(BufferedImage image, float quality) throws IOException {
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    var bytes = new ByteArrayOutputStream();
    try (var out = new MemoryCacheImageOutputStream(bytes)) {
      var param = writer.getDefaultWriteParam();
      param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      param.setCompressionQuality(quality);
      writer.setOutput(out);
      // No IIOMetadata: the file carries the JFIF header and the pixels, nothing else.
      writer.write(null, new IIOImage(image, null, null), param);
    } finally {
      writer.dispose();
    }
    return bytes.toByteArray();
  }
}
