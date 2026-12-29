package com.queueless;

import java.util.List;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(packages = "com.queueless", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final List<String> MODULES = List.of("auth", "organization", "branch", "department", "doctor",
            "patient", "appointment", "queue", "scheduling", "notification", "analytics", "audit", "realtime", "sample");

    /** A module may use another module's api package and nothing else of it. */
    @ArchTest
    static final ArchRule modulesMeetOnlyThroughTheirApi = CompositeArchRule.of(MODULES.stream()
            .map(module -> (ArchRule) noClasses().that().resideOutsideOfPackage("com.queueless." + module + "..")
                    .should().dependOnClassesThat(internalsOf(module)).allowEmptyShould(true))
            .toList());

    @ArchTest
    static final ArchRule sharedCodeKnowsNoModule = noClasses().that().resideInAPackage("com.queueless.shared..")
            .should().dependOnClassesThat(new DescribedPredicate<>("belong to a business module") {
                @Override
                public boolean test(JavaClass type) {
                    return MODULES.stream().anyMatch(m -> type.getPackageName().startsWith("com.queueless." + m));
                }
            });

    @ArchTest
    static final ArchRule modulesHaveNoCycles = slices().matching("com.queueless.(*)..").should().beFreeOfCycles();

    private static DescribedPredicate<JavaClass> internalsOf(String module) {
        String root = "com.queueless." + module + ".";
        return new DescribedPredicate<>("are internal to " + module) {
            @Override
            public boolean test(JavaClass type) {
                return type.getPackageName().startsWith(root) && !type.getPackageName().startsWith(root + "api");
            }
        };
    }
}
