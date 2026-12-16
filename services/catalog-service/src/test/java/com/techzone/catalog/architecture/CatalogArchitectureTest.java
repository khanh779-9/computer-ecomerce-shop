package com.techzone.catalog.architecture;

import com.techzone.catalog.domain.repository.CatalogEventAuditRepository;
import com.techzone.catalog.domain.repository.CatalogProductProjectionRepository;
import com.techzone.catalog.domain.repository.CatalogProductRepository;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Executable boundary rules for Clean Architecture. A future refactor that
 * moves a framework dependency into domain/application fails the build.
 */
@AnalyzeClasses(
        packages = "com.techzone.catalog",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class CatalogArchitectureTest {

    @ArchTest
    static final ArchRule domain_must_not_depend_on_frameworks = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..",
                    "org.hibernate..",
                    "jakarta.persistence..",
                    "jakarta.servlet.."
            );

    @ArchTest
    static final ArchRule application_must_not_depend_on_outer_or_framework_layers = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..infrastructure..",
                    "..interfaces..",
                    "org.springframework..",
                    "org.hibernate..",
                    "jakarta.persistence..",
                    "jakarta.servlet.."
            );

    @ArchTest
    static final ArchRule inner_and_interface_layers_must_not_depend_on_infrastructure = noClasses()
            .that().resideInAnyPackage("..domain..", "..application..", "..interfaces..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..");

    @ArchTest
    static final ArchRule product_query_port_is_implemented_in_infrastructure = classes()
            .that().implement(CatalogProductRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule projection_port_is_implemented_in_infrastructure = classes()
            .that().implement(CatalogProductProjectionRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule audit_port_is_implemented_in_infrastructure = classes()
            .that().implement(CatalogEventAuditRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");
}
