package dev.platform.reading.tuvi.adapter.out.eval;

import dev.platform.reading.core.application.qa.QaCapturePort;
import dev.platform.reading.core.domain.qa.Prompt;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * Local eval only: writes each model prompt and the raw model outputs to {@code
 * <dir>/<reading_id>-<seq>.json} ({@code messages}, {@code raw} = the last output, {@code attempts}
 * = every output in order, {@code provider}). Enabled by {@code QA_EVAL_CAPTURE_DIR} only when
 * {@code DEPLOY_ENV=local} ({@link #fromEnv}); no k8s manifest sets either. Prompts carry no name,
 * id or birth datum, but may carry the question text: never point this at real users.
 */
public final class FileQaCapture implements QaCapturePort {

  private static final Logger LOG = LoggerFactory.getLogger(FileQaCapture.class);
  private static final JsonMapper JSON = JsonMapper.shared();

  private final Path dir;

  FileQaCapture(Path dir) {
    this.dir = dir;
  }

  /**
   * The capture for {@code captureDir}: {@link QaCapturePort#NONE} when it is blank, and also (with
   * a WARN) when {@code deployEnv} is anything but {@code local}, so a stray variable in any other
   * environment records nothing.
   */
  public static QaCapturePort fromEnv(String captureDir, String deployEnv) {
    if (captureDir == null || captureDir.isBlank()) {
      return QaCapturePort.NONE;
    }
    if (!"local".equals(deployEnv == null ? "" : deployEnv.strip())) {
      LOG.warn("qa eval capture ignored: QA_EVAL_CAPTURE_DIR is set but DEPLOY_ENV is not local");
      return QaCapturePort.NONE;
    }
    LOG.warn("qa eval capture on: prompts and raw model output are written to disk");
    return new FileQaCapture(Path.of(captureDir.strip()));
  }

  @Override
  public synchronized void capture(
      UUID readingId, int seq, Prompt prompt, String raw, String provider) {
    Path file = dir.resolve(readingId + "-" + seq + ".json");
    try {
      Files.createDirectories(dir);
      List<String> attempts = new ArrayList<>();
      if (Files.exists(file)) {
        Object prior = JSON.readValue(file.toFile(), Map.class).get("attempts");
        if (prior instanceof List<?> list) {
          list.forEach(a -> attempts.add(String.valueOf(a)));
        }
      }
      if (raw != null) {
        attempts.add(raw);
      }
      Map<String, Object> out = new LinkedHashMap<>();
      out.put("reading_id", readingId.toString());
      out.put("seq", seq);
      List<Map<String, String>> messages = new ArrayList<>();
      for (Prompt.Msg m : prompt.messages()) {
        messages.add(Map.of("role", m.role(), "content", m.content()));
      }
      out.put("messages", messages);
      out.put("raw", attempts.isEmpty() ? null : attempts.getLast());
      out.put("attempts", attempts);
      out.put("provider", provider);
      Files.writeString(file, JSON.writeValueAsString(out), StandardCharsets.UTF_8);
    } catch (IOException | RuntimeException e) {
      // an eval aid must never break an answer: logged, and the answer goes on
      LOG.warn("qa eval capture failed: {}", e.getClass().getSimpleName());
    }
  }
}
