package dev.platform.reading.tuvi.adapter.out.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import dev.platform.reading.core.adapter.out.knowledge.JsonlKnowledgeImporter;
import dev.platform.reading.core.application.site.KnowledgeKeyPolicy;
import dev.platform.reading.tuvi.adapter.out.chart.ChartMapper;
import dev.platform.reading.tuvi.application.BasicReading;
import dev.platform.reading.tuvi.application.Birth;
import dev.platform.reading.tuvi.application.ChartPort;
import dev.platform.reading.tuvi.application.ChartResult;
import dev.platform.reading.tuvi.application.DailyResult;
import dev.platform.reading.tuvi.application.KnowledgePort;
import dev.platform.reading.tuvi.application.ReadingCachePort;
import dev.platform.reading.tuvi.application.ReadingService;
import dev.platform.reading.tuvi.domain.KnowledgeKey;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** One basic reading over the real seed: knowledge costs a fixed few statements, not one a text. */
class KnowledgeStatementsIT {

  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  static final AtomicInteger STATEMENTS = new AtomicInteger();
  static JdbcTemplate jdbc;

  /** Counts every statement the JDBC driver is asked to prepare or create. */
  static final class CountingDataSource extends DelegatingDataSource {
    CountingDataSource(DataSource target) {
      super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
      Connection c = super.getConnection();
      return (Connection)
          Proxy.newProxyInstance(
              Connection.class.getClassLoader(),
              new Class<?>[] {Connection.class},
              (proxy, method, args) -> {
                if (method.getName().equals("prepareStatement")
                    || method.getName().equals("createStatement")) {
                  STATEMENTS.incrementAndGet();
                }
                try {
                  return method.invoke(c, args);
                } catch (InvocationTargetException e) {
                  throw e.getCause();
                }
              });
    }
  }

  /** Accepts the seed as-is; the tuvi policy itself is tested in JsonlKnowledgeImporterIT. */
  static final KnowledgeKeyPolicy SEED_POLICY =
      new KnowledgeKeyPolicy() {
        @Override
        public boolean valid(String key) {
          return true;
        }

        @Override
        public Set<String> langs() {
          return Set.of("vi");
        }

        @Override
        public Set<String> topics() {
          return Set.of();
        }

        @Override
        public boolean validTopic(String topic) {
          return true;
        }
      };

  static final ChartPort CHARTS =
      new ChartPort() {
        @Override
        public ChartResult chart(Birth birth) {
          try (InputStream in =
              KnowledgeStatementsIT.class.getResourceAsStream("/chart-fixture.json")) {
            return new ChartResult(
                ChartMapper.chart(JsonMapper.shared().readTree(in)), "hash-1", "iztro-default");
          } catch (IOException e) {
            throw new UncheckedIOException(e);
          }
        }

        @Override
        public DailyResult daily(Birth birth, LocalDate date) {
          throw new UnsupportedOperationException("not used");
        }
      };

  static final ReadingCachePort NO_CACHE =
      new ReadingCachePort() {
        @Override
        public Optional<BasicReading> find(String chartHash, long version, int renderVersion) {
          return Optional.empty();
        }

        @Override
        public void put(BasicReading reading, int renderVersion) {
          // the test counts knowledge statements only
        }
      };

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var ds =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
    new JsonlKnowledgeImporter(
            SEED_POLICY, new JdbcTemplate(ds), new DataSourceTransactionManager(ds))
        .importDir(Path.of("..", "..", "knowledge", "tuvi"));
    jdbc = new JdbcTemplate(new CountingDataSource(ds));
  }

  @Test
  void a_basic_reading_runs_a_fixed_few_knowledge_statements_not_one_per_text() {
    var repository = new JdbcKnowledgeRepository(jdbc, false);
    AtomicInteger lookups = new AtomicInteger();
    KnowledgePort counted =
        new KnowledgePort() {
          @Override
          public Optional<String> find(KnowledgeKey key, String lang) {
            lookups.incrementAndGet();
            return repository.find(key, lang);
          }

          @Override
          public long version() {
            return repository.version();
          }
        };
    var service = new ReadingService(CHARTS, counted, NO_CACHE);
    Birth birth = new Birth("1994-03-12T08:30", null, "male", null);

    STATEMENTS.set(0);
    BasicReading first = service.basic(birth);
    int firstStatements = STATEMENTS.get();
    int lookupsPerReading = lookups.get();
    STATEMENTS.set(0);
    BasicReading second = service.basic(birth);
    int secondStatements = STATEMENTS.get();

    // Before the snapshot every lookup was one query, plus one for version().
    System.out.printf(
        "basic reading: %d knowledge lookups; before %d statements; after %d (first), %d (next)%n",
        lookupsPerReading, lookupsPerReading + 1, firstStatements, secondStatements);
    assertThat(first.sections()).hasSize(15);
    assertThat(second).isEqualTo(first);
    assertThat(lookupsPerReading).isGreaterThan(20);
    assertThat(firstStatements).as("version() + version check + snapshot load").isEqualTo(3);
    assertThat(secondStatements).as("version() only, snapshot still fresh").isEqualTo(1);
  }
}
