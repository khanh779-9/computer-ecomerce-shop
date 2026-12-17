package com.techzone.payment.architecture;

import com.techzone.payment.domain.repository.PaymentRefundRequestRepository;
import com.techzone.payment.domain.repository.PaymentTransactionRepository;
import com.techzone.payment.domain.repository.PaymentWebhookEventRepository;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
        packages = "com.techzone.payment",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class PaymentArchitectureTest {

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
    static final ArchRule transaction_repository_is_implemented_in_infrastructure = classes()
            .that().implement(PaymentTransactionRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule webhook_repository_is_implemented_in_infrastructure = classes()
            .that().implement(PaymentWebhookEventRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule refund_repository_is_implemented_in_infrastructure = classes()
            .that().implement(PaymentRefundRequestRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");
}
