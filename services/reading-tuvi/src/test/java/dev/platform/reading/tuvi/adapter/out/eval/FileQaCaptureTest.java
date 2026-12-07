package dev.platform.reading.tuvi.adapter.out.eval;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.application.qa.QaCapturePort;
import dev.platform.reading.core.domain.qa.Prompt;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileQaCaptureTest {

  private static final Prompt PROMPT =
      new Prompt(
          List.of(new Prompt.Msg("system", "luật"), new Prompt.Msg("user", "CÂU HỎI: ...")), 350);

  @TempDir Path dir;

  @Test
  void off_unless_a_dir_is_set_and_the_env_is_local() {
    assertThat(FileQaCapture.fromEnv(null, "local")).isSameAs(QaCapturePort.NONE);
    assertThat(FileQaCapture.fromEnv(" ", "local")).isSameAs(QaCapturePort.NONE);
    assertThat(FileQaCapture.fromEnv(dir.toString(), null)).isSameAs(QaCapturePort.NONE);
    assertThat(FileQaCapture.fromEnv(dir.toString(), "")).isSameAs(QaCapturePort.NONE);
    assertThat(FileQaCapture.fromEnv(dir.toString(), "prod")).isSameAs(QaCapturePort.NONE);
    assertThat(FileQaCapture.fromEnv(dir.toString(), "e2e")).isSameAs(QaCapturePort.NONE);
    assertThat(FileQaCapture.fromEnv(dir.toString(), "local")).isInstanceOf(FileQaCapture.class);
  }

  @Test
  void writes_the_prompt_then_every_raw_output_per_reading_and_seq() throws IOException {
    QaCapturePort capture = FileQaCapture.fromEnv(dir.toString(), "local");
    UUID id = UUID.randomUUID();
    capture.capture(id, 0, PROMPT, null, null);
    String first = Files.readString(dir.resolve(id + "-0.json"), StandardCharsets.UTF_8);
    assertThat(first).contains("\"messages\"", "CÂU HỎI", "\"raw\":null");

    capture.capture(id, 0, PROMPT, "lần một", "gemini");
    capture.capture(id, 0, PROMPT, "lần hai", "gemini");
    String last = Files.readString(dir.resolve(id + "-0.json"), StandardCharsets.UTF_8);
    assertThat(last).contains("\"raw\":\"lần hai\"", "\"attempts\":[\"lần một\",\"lần hai\"]");
  }

  @Test
  void a_write_failure_never_throws() throws IOException {
    Path file = dir.resolve("not-a-dir");
    Files.writeString(file, "x");
    FileQaCapture.fromEnv(file.toString(), "local")
        .capture(UUID.randomUUID(), 0, PROMPT, "raw", "gemini");
  }

  /** The capture is a local eval aid: no k8s manifest may ever turn it on. */
  @Test
  void no_k8s_manifest_sets_the_capture_dir() throws IOException {
    Path k8s = Path.of("../../deploy/k8s");
    assertThat(k8s).isDirectory();
    try (Stream<Path> files = Files.walk(k8s)) {
      for (Path f : files.filter(Files::isRegularFile).toList()) {
        assertThat(new String(Files.readAllBytes(f), StandardCharsets.UTF_8))
            .as(f.toString())
            .doesNotContain("QA_EVAL_CAPTURE");
      }
    }
  }
}
