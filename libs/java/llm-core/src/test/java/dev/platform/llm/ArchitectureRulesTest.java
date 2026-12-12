package dev.platform.llm;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import dev.platform.llm.archfixture.ReadingDependent;
import dev.platform.llm.archfixture.domain.SpringLeakingDomain;
import org.junit.jupiter.api.Test;

/** The rules of {@link ArchitectureTest} catch what they are meant to catch. */
class ArchitectureRulesTest {

  @Test
  void domain_rule_rejects_a_spring_dependency() {
    var classes = new ClassFileImporter().importClasses(SpringLeakingDomain.class);

    assertThatThrownBy(() -> ArchitectureTest.domain_has_no_framework_dependencies.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("org.springframework");
  }

  @Test
  void reading_rule_rejects_a_reading_dependency() {
    var classes = new ClassFileImporter().importClasses(ReadingDependent.class);

    assertThatThrownBy(() -> ArchitectureTest.no_reading_dependencies.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("dev.platform.reading.archfixture.ReadingType");
  }
}
