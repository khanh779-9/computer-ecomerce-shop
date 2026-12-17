package com.techzone.identity.architecture;

import com.techzone.identity.domain.port.PasswordHasher;
import com.techzone.identity.domain.port.TokenIssuer;
import com.techzone.identity.domain.port.TransactionRunner;
import com.techzone.identity.domain.repository.AddressRepository;
import com.techzone.identity.domain.repository.IdentityAccountRepository;
import com.techzone.identity.domain.repository.SystemSettingRepository;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
        packages = "com.techzone.identity",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class IdentityArchitectureTest {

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
    static final ArchRule repository_ports_are_implemented_in_infrastructure = classes()
            .that().implement(IdentityAccountRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule address_repository_is_implemented_in_infrastructure = classes()
            .that().implement(AddressRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule setting_repository_is_implemented_in_infrastructure = classes()
            .that().implement(SystemSettingRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule transaction_runner_is_implemented_in_infrastructure = classes()
            .that().implement(TransactionRunner.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule password_port_is_implemented_in_infrastructure = classes()
            .that().implement(PasswordHasher.class)
            .should().resideInAPackage("..infrastructure..");

    @ArchTest
    static final ArchRule token_port_is_implemented_in_infrastructure = classes()
            .that().implement(TokenIssuer.class)
            .should().resideInAPackage("..infrastructure..");
}
