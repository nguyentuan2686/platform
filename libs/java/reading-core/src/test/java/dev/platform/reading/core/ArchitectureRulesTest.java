package dev.platform.reading.core;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import dev.platform.reading.core.archfixture.domain.JacksonLeakingDomain;
import org.junit.jupiter.api.Test;

class ArchitectureRulesTest {

  @Test
  void domain_rule_rejects_a_framework_dependency() {
    var classes = new ClassFileImporter().importClasses(JacksonLeakingDomain.class);

    assertThatThrownBy(() -> ArchitectureTest.domain_has_no_framework_dependencies.check(classes))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("tools.jackson");
  }
}
