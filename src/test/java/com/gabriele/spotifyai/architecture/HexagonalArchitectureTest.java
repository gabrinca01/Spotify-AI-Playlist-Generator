package com.gabriele.spotifyai.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Ongoing protection for hexagonal dependency direction.
 *
 * <p>These rules catch accidental application → infrastructure and domain → framework leaks.
 */
@AnalyzeClasses(
        packages = "com.gabriele.spotifyai",
        importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalArchitectureTest {

    @ArchTest
    static final ArchRule domainMustNotDependOnInfrastructure = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
            .because("domain must stay free of adapters and frameworks");

    @ArchTest
    static final ArchRule domainMustNotDependOnSpring = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..")
            .because("domain must not depend on Spring");

    @ArchTest
    static final ArchRule domainMustNotDependOnPersistenceOrSerializationFrameworks = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "jakarta.persistence..", "org.hibernate..", "com.fasterxml.jackson..")
            .because("persistence and JSON mapping belong to adapters, not domain objects");

    @ArchTest
    static final ArchRule applicationMustNotDependOnInfrastructure = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
            .because("application depends on ports, not adapters");

    @ArchTest
    static final ArchRule applicationMustNotDependOnSpringAi = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.ai..")
            .because("Spring AI stays in infrastructure adapters");

    @ArchTest
    static final ArchRule evaluationMustNotDependOnSpringAi = noClasses()
            .that().resideInAPackage("com.gabriele.spotifyai.evaluation..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.ai..")
            .because("evaluation core stays provider-agnostic; Spring AI only in live CLI adapters");

    @ArchTest
    static final ArchRule evaluationMustNotDependOnInfrastructure = noClasses()
            .that().resideInAPackage("com.gabriele.spotifyai.evaluation..")
            .should().dependOnClassesThat().resideInAPackage("com.gabriele.spotifyai.infrastructure..")
            .because("evaluation core depends on domain/ports, not adapters");

    @ArchTest
    static final ArchRule applicationMustNotDependOnEvaluation = noClasses()
            .that().resideInAPackage("com.gabriele.spotifyai.application..")
            .should().dependOnClassesThat().resideInAPackage("com.gabriele.spotifyai.evaluation..")
            .because("production use cases must not depend on the evaluation harness");
}
