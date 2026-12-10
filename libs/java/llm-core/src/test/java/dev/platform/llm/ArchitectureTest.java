package dev.platform.llm;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.beans.factory.annotation.Autowired;

/** llm-core is platform infrastructure: no app (reading) code, hexagonal, framework-free domain. */
@AnalyzeClasses(packages = "dev.platform.llm", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule no_reading_dependencies =
      noClasses()
          .that()
          .resideInAPackage("dev.platform.llm..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("dev.platform.reading..");

  @ArchTest
  static final ArchRule domain_and_application_do_not_depend_on_adapters =
      noClasses()
          .that()
          .resideInAnyPackage("..domain..", "..application..")
          .should()
          .dependOnClassesThat()
          .resideInAPackage("..adapter..");

  @ArchTest
  static final ArchRule domain_has_no_framework_dependencies =
      noClasses()
          .that()
          .resideInAPackage("..domain..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "org.springframework..",
              "jakarta..",
              "tools.jackson..",
              "com.fasterxml..",
              "io.opentelemetry..");

  @ArchTest
  static final ArchRule application_has_no_spring_dependencies =
      noClasses()
          .that()
          .resideInAPackage("..application..")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage("org.springframework..", "jakarta..");

  @ArchTest
  static final ArchRule constructor_injection =
      noFields().should().beAnnotatedWith(Autowired.class);
}
