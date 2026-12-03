package dev.platform.reading.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.beans.factory.annotation.Autowired;

@AnalyzeClasses(
    packages = "dev.platform.reading.core",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule no_site_specific_dependencies =
      noClasses().should().dependOnClassesThat().resideInAPackage("dev.platform.reading.tuvi..");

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
              "org.springframework..", "jakarta..", "tools.jackson..", "com.fasterxml..")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule constructor_injection =
      com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields()
          .should()
          .beAnnotatedWith(Autowired.class);
}
