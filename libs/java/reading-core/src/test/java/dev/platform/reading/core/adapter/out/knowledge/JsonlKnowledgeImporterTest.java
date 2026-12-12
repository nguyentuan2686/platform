package dev.platform.reading.core.adapter.out.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.platform.reading.core.application.site.KnowledgeKeyPolicy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class JsonlKnowledgeImporterTest {

  @TempDir Path dir;

  @Test
  void validates_the_site_policy_before_starting_a_database_transaction() throws IOException {
    Files.writeString(
        dir.resolve("sample.jsonl"),
        """
        {"key":"astro:planet=Venus:sign=Taurus","school":"tropical-v1","lang":"en","topic":"love","content":"Fixture.","source_ref":"test","status":"approved"}
        """);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    var tuvi = new JsonlKnowledgeImporter(new Policy("tuvi:", "vi", "tinh-duyen"), jdbc, tx);

    assertThatThrownBy(() -> tuvi.importDir(dir))
        .isInstanceOf(KnowledgeImportException.class)
        .hasMessage("sample.jsonl:1: invalid knowledge key");
    verifyNoInteractions(jdbc, tx);

    when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    var astro = new JsonlKnowledgeImporter(new Policy("astro:", "en", "love"), jdbc, tx);
    assertThat(astro.importDir(dir)).isEqualTo(new ImportResult(1, 0, 0));
  }

  @Test
  void change_listeners_run_after_an_import_that_changed_rows_never_after_a_rejected_one()
      throws IOException {
    Path file = dir.resolve("sample.jsonl");
    Files.writeString(
        file,
        """
        {"key":"astro:planet=Venus:sign=Taurus","school":"tropical-v1","lang":"en","topic":"love","content":"Fixture.","source_ref":"test","status":"approved"}
        """);
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    var importer = new JsonlKnowledgeImporter(new Policy("astro:", "en", "love"), jdbc, tx);
    int[] calls = {0};
    importer.onChange(() -> calls[0]++);

    importer.importDir(dir);
    assertThat(calls[0]).isEqualTo(1);

    Files.writeString(file, "{not json\n");
    assertThatThrownBy(() -> importer.importDir(dir)).isInstanceOf(KnowledgeImportException.class);
    assertThat(calls[0]).isEqualTo(1);
  }

  private record Policy(String prefix, String lang, String topic) implements KnowledgeKeyPolicy {
    @Override
    public boolean valid(String key) {
      return key.startsWith(prefix);
    }

    @Override
    public Set<String> langs() {
      return Set.of(lang);
    }

    @Override
    public Set<String> topics() {
      return Set.of(topic);
    }
  }
}
