package com.techzone.engagement.architecture;

import com.techzone.engagement.domain.repository.NotificationRepository;
import com.techzone.engagement.domain.repository.ReviewRepository;
import com.techzone.engagement.domain.repository.SnapshotRepository;
import com.techzone.engagement.domain.repository.WarrantyRepository;
import com.techzone.engagement.domain.repository.WishlistRepository;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
        packages = "com.techzone.engagement",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class EngagementArchitectureTest {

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
    static final ArchRule warranty_repository_is_implemented_in_infrastructure = classes()
            .that().implement(WarrantyRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule notification_repository_is_implemented_in_infrastructure = classes()
            .that().implement(NotificationRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule snapshot_repository_is_implemented_in_infrastructure = classes()
            .that().implement(SnapshotRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule review_repository_is_implemented_in_infrastructure = classes()
            .that().implement(ReviewRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");

    @ArchTest
    static final ArchRule wishlist_repository_is_implemented_in_infrastructure = classes()
            .that().implement(WishlistRepository.class)
            .should().resideInAPackage("..infrastructure.persistence..");
}
