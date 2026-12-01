package com.fromdevtodev.northside;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * The module boundaries, enforced on every build.
 * If someone in Bookings imports a class from patients.internal, this test fails and the build stops.
 */
@AnalyzeClasses(packages = "com.fromdevtodev.northside", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundariesTest {

    @ArchTest
    static final ArchRule patientsInternalsStayInsidePatients = noClasses()
            .that().resideOutsideOfPackage("..patients..")
            .should().dependOnClassesThat().resideInAPackage("..patients.internal..");

    @ArchTest
    static final ArchRule notificationsInternalsStayInsideNotifications = noClasses()
            .that().resideOutsideOfPackage("..notifications..")
            .should().dependOnClassesThat().resideInAPackage("..notifications.internal..");

    @ArchTest
    static final ArchRule billingInternalsStayInsideBilling = noClasses()
            .that().resideOutsideOfPackage("..billing..")
            .should().dependOnClassesThat().resideInAPackage("..billing.internal..");

    /** Modules may depend on each other's public interfaces, but never in a circle. */
    @ArchTest
    static final ArchRule modulesAreFreeOfCycles = slices()
            .matching("com.fromdevtodev.northside.(*)..")
            .should().beFreeOfCycles();
}
