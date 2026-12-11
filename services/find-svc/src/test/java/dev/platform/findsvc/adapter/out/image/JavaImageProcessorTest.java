package dev.platform.findsvc.adapter.out.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.GpsDirectory;
import dev.platform.findsvc.application.port.ImageRejected;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class JavaImageProcessorTest {

  final JavaImageProcessor processor = new JavaImageProcessor();

  /** Left half red, right half blue. */
  static BufferedImage twoColors(int w, int h) {
    var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    g.setColor(Color.RED);
    g.fillRect(0, 0, w / 2, h);
    g.setColor(Color.BLUE);
    g.fillRect(w / 2, 0, w - w / 2, h);
    g.dispose();
    return image;
  }

  static byte[] encode(BufferedImage image, String format) throws Exception {
    var out = new ByteArrayOutputStream();
    ImageIO.write(image, format, out);
    return out.toByteArray();
  }

  /**
   * The JPEG with an APP1 Exif segment (big-endian TIFF) holding orientation {@code orientation}, a
   * GPS IFD with a latitude reference and a camera make string, inserted after SOI.
   */
  static byte[] withExif(byte[] jpeg, int orientation) {
    var tiff = new ByteArrayOutputStream();
    // Header: "MM", 42, offset of IFD0 = 8.
    writeBytes(tiff, 'M', 'M', 0, 42, 0, 0, 0, 8);
    // IFD0 at 8: 2 entries (2 + 2*12 + 4 = 30 bytes) -> GPS IFD at 38.
    writeBytes(tiff, 0, 2);
    writeBytes(tiff, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation, 0, 0); // Orientation, SHORT
    writeBytes(tiff, 0x88, 0x25, 0, 4, 0, 0, 0, 1, 0, 0, 0, 38); // GPSInfo, LONG -> 38
    writeBytes(tiff, 0, 0, 0, 0); // next IFD
    // GPS IFD at 38: 1 entry, GPSLatitudeRef = "N\0" (ASCII, 2 bytes, inline).
    writeBytes(tiff, 0, 1);
    writeBytes(tiff, 0, 1, 0, 2, 0, 0, 0, 2, 'N', 0, 0, 0);
    writeBytes(tiff, 0, 0, 0, 0);
    var payload = new ByteArrayOutputStream();
    payload.writeBytes("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
    payload.writeBytes(tiff.toByteArray());
    var segment = new ByteArrayOutputStream();
    int length = payload.size() + 2;
    writeBytes(segment, 0xFF, 0xE1, length >> 8, length & 0xFF);
    segment.writeBytes(payload.toByteArray());
    var out = new ByteArrayOutputStream();
    out.write(jpeg, 0, 2); // SOI
    out.writeBytes(segment.toByteArray());
    out.write(jpeg, 2, jpeg.length - 2);
    return out.toByteArray();
  }

  private static void writeBytes(ByteArrayOutputStream out, int... bytes) {
    for (int b : bytes) {
      out.write(b);
    }
  }

  static boolean hasApp1(byte[] jpeg) {
    // Walk the marker segments up to the start of scan.
    int i = 2;
    while (i + 4 <= jpeg.length && (jpeg[i] & 0xFF) == 0xFF) {
      int marker = jpeg[i + 1] & 0xFF;
      if (marker == 0xE1) {
        return true;
      }
      if (marker == 0xDA) {
        return false;
      }
      i += 2 + (((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF));
    }
    return false;
  }

  @Test
  void the_exif_fixture_is_really_readable_before_processing() throws Exception {
    var source = withExif(encode(twoColors(200, 100), "jpg"), 6);

    var metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(source));

    assertThat(metadata.getFirstDirectoryOfType(ExifIFD0Directory.class).getInt(0x0112))
        .isEqualTo(6);
    assertThat(metadata.getFirstDirectoryOfType(GpsDirectory.class)).isNotNull();
    assertThat(hasApp1(source)).isTrue();
  }

  @Test
  void orientation_6_rotates_200x100_to_100x200_and_strips_all_metadata() throws Exception {
    var source = withExif(encode(twoColors(200, 100), "jpg"), 6);

    var result = processor.process(source);

    assertThat(result.width()).isEqualTo(100);
    assertThat(result.height()).isEqualTo(200);
    var out = ImageIO.read(new ByteArrayInputStream(result.jpeg()));
    assertThat(out.getWidth()).isEqualTo(100);
    assertThat(out.getHeight()).isEqualTo(200);
    // Clockwise rotation: the red left half is now the top.
    assertThat(new Color(out.getRGB(50, 20)).getRed()).isGreaterThan(200);
    assertThat(new Color(out.getRGB(50, 180)).getBlue()).isGreaterThan(200);
    assertThat(hasApp1(result.jpeg())).isFalse();
    var metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(result.jpeg()));
    assertThat(metadata.getFirstDirectoryOfType(GpsDirectory.class)).isNull();
    assertThat(metadata.getFirstDirectoryOfType(ExifIFD0Directory.class)).isNull();
    assertThat(new String(result.jpeg(), StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
  }

  @Test
  void a_png_is_accepted_and_comes_out_as_jpeg() throws Exception {
    var result = processor.process(encode(twoColors(64, 48), "png"));

    assertThat(result.jpeg()[0] & 0xFF).isEqualTo(0xFF);
    assertThat(result.jpeg()[1] & 0xFF).isEqualTo(0xD8);
    assertThat(result.width()).isEqualTo(64);
    assertThat(result.height()).isEqualTo(48);
  }

  @Test
  void more_than_10_megabytes_is_too_large() {
    var big = new byte[12 * 1024 * 1024];
    big[0] = (byte) 0xFF;
    big[1] = (byte) 0xD8;
    big[2] = (byte) 0xFF;

    assertThatThrownBy(() -> processor.process(big))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("too_large"));
  }

  @Test
  void a_pdf_named_jpg_is_an_unsupported_type() {
    var pdf =
        "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n".getBytes(StandardCharsets.US_ASCII);

    assertThatThrownBy(() -> processor.process(pdf))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("unsupported_type"));
  }

  @Test
  void a_gif_and_an_empty_file_are_unsupported_types() {
    assertThatThrownBy(() -> processor.process("GIF89a....".getBytes(StandardCharsets.US_ASCII)))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("unsupported_type"));
    assertThatThrownBy(() -> processor.process(new byte[0]))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("unsupported_type"));
  }

  @Test
  void a_truncated_jpeg_and_a_fake_webp_are_unreadable() throws Exception {
    var jpeg = encode(twoColors(64, 48), "jpg");
    var truncated = java.util.Arrays.copyOf(jpeg, 20);
    var webp = "RIFF\u0010\0\0\0WEBPVP8 garbage-garbage".getBytes(StandardCharsets.ISO_8859_1);

    assertThatThrownBy(() -> processor.process(truncated))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("unreadable"));
    assertThatThrownBy(() -> processor.process(webp))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("unreadable"));
  }

  @Test
  void a_4000x3000_photo_shrinks_to_1280_on_the_long_edge_and_300_kb() throws Exception {
    var image = new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB);
    var random = new Random(7);
    for (int y = 0; y < 3000; y++) {
      for (int x = 0; x < 4000; x++) {
        int r = (int) (128 + 100 * Math.sin(x / 300.0)) + random.nextInt(9);
        int g = (int) (128 + 100 * Math.cos(y / 250.0)) + random.nextInt(9);
        int b = ((x + y) / 24) % 256;
        image.setRGB(x, y, (Math.min(r, 255) << 16) | (Math.min(g, 255) << 8) | b);
      }
    }

    var result = processor.process(encode(image, "jpg"));

    assertThat(result.width()).isEqualTo(1280);
    assertThat(result.height()).isEqualTo(960);
    assertThat(result.jpeg().length).isLessThanOrEqualTo(300 * 1024);
  }

  @Test
  void incompressible_noise_still_ends_within_the_size_budget() throws Exception {
    var image = new BufferedImage(1500, 1000, BufferedImage.TYPE_INT_RGB);
    var random = new Random(11);
    for (int y = 0; y < 1000; y++) {
      for (int x = 0; x < 1500; x++) {
        image.setRGB(x, y, random.nextInt(0x1000000));
      }
    }

    var result = processor.process(encode(image, "png"));

    assertThat(result.jpeg().length).isLessThanOrEqualTo(300 * 1024);
    assertThat(Math.max(result.width(), result.height())).isLessThanOrEqualTo(1280);
  }

  /** A PNG that declares {@code w}x{@code h} and carries no pixel data at all. */
  static byte[] pngDeclaring(int w, int h) {
    var out = new ByteArrayOutputStream();
    out.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
    var ihdr = java.nio.ByteBuffer.allocate(13);
    ihdr.putInt(w).putInt(h).put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
    chunk(out, "IHDR", ihdr.array());
    chunk(out, "IEND", new byte[0]);
    return out.toByteArray();
  }

  private static void chunk(ByteArrayOutputStream out, String type, byte[] data) {
    var crc = new java.util.zip.CRC32();
    crc.update(type.getBytes(StandardCharsets.US_ASCII));
    crc.update(data);
    out.writeBytes(java.nio.ByteBuffer.allocate(4).putInt(data.length).array());
    out.writeBytes(type.getBytes(StandardCharsets.US_ASCII));
    out.writeBytes(data);
    out.writeBytes(java.nio.ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
  }

  /** A WebP (VP8X) header declaring a {@code w}x{@code h} canvas and nothing else. */
  static byte[] webpDeclaring(int w, int h) {
    var vp8x = java.nio.ByteBuffer.allocate(18).order(java.nio.ByteOrder.LITTLE_ENDIAN);
    vp8x.put("VP8X".getBytes(StandardCharsets.US_ASCII)).putInt(10).putInt(0);
    vp8x.put((byte) ((w - 1) & 0xFF))
        .put((byte) (((w - 1) >> 8) & 0xFF))
        .put((byte) ((w - 1) >> 16));
    // Height is written below; ByteBuffer is full after 3 more bytes.
    var out = new ByteArrayOutputStream();
    out.writeBytes("RIFF".getBytes(StandardCharsets.US_ASCII));
    out.writeBytes(
        java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(22).array());
    out.writeBytes("WEBP".getBytes(StandardCharsets.US_ASCII));
    out.write(vp8x.array(), 0, 15);
    out.write((h - 1) & 0xFF);
    out.write(((h - 1) >> 8) & 0xFF);
    out.write((h - 1) >> 16);
    return out.toByteArray();
  }

  @Test
  void a_png_declaring_50000x50000_is_refused_from_its_header_without_decoding() {
    var bomb = pngDeclaring(50_000, 50_000);

    var start = System.nanoTime();
    assertThatThrownBy(() -> processor.process(bomb))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("too_large"));

    assertThat(bomb.length).isLessThan(100);
    assertThat(java.time.Duration.ofNanos(System.nanoTime() - start))
        .isLessThan(java.time.Duration.ofSeconds(2));
  }

  @Test
  void a_png_just_over_the_40_million_pixel_cap_is_too_large() {
    assertThatThrownBy(() -> processor.process(pngDeclaring(8_000, 5_001)))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("too_large"));
  }

  @Test
  void a_webp_declaring_20_million_pixels_is_too_large_before_decoding() {
    assertThatThrownBy(() -> processor.process(webpDeclaring(5_000, 4_000)))
        .isInstanceOfSatisfying(
            ImageRejected.class, e -> assertThat(e.reason()).isEqualTo("too_large"));
  }

  @Test
  void a_big_but_allowed_png_is_decoded_subsampled_and_shrunk() throws Exception {
    // 6000x5000 = 30 MP, under the cap: ends at 1280x1067 without a full-size raster.
    var image = new BufferedImage(6000, 5000, BufferedImage.TYPE_BYTE_GRAY);
    var png = encode(image, "png");

    var result = processor.process(png);

    assertThat(result.width()).isEqualTo(1280);
    assertThat(result.height()).isBetween(1060, 1070);
  }
}
