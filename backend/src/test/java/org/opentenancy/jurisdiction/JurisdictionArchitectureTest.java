package org.opentenancy.jurisdiction;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.regex.Pattern;

import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;
import org.opentenancy.accounting.GermanRuleBypass;

/**
 * ADR-033: callers never use the German rules directly. The third working day (§ 556b BGB), the statement deadline
 * (§ 556 (3) BGB) and the German heating limits (HeizkostenV) are reached only through the {@code GERMANY}
 * implementations of {@code RentDueLaw}, {@code UtilityStatementLaw} and {@code HeatingCostLaw}, which
 * {@code of(Jurisdiction)} chooses per property.
 */
class JurisdictionArchitectureTest {

    private static final String ACCOUNTING = "org.opentenancy.accounting.";

    /** The law classes, their constants and their anonymous implementations ({@code UtilityStatementLaw$1}). */
    private static final Pattern LAW_CLASSES = Pattern.compile(
            Pattern.quote(ACCOUNTING) + "(RentDueLaw|UtilityStatementLaw|HeatingCostLaw)(\\$.*)?");

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("org.opentenancy");

    /** The German rules: methods (calls and method references) and the constants of the German implementations. */
    private static final List<GermanRule> GERMAN_RULES = List.of(
            new GermanRule(ACCOUNTING + "WorkingDays", "thirdWorkingDay"),
            new GermanRule(ACCOUNTING + "StatementSendingService", "deadline"),
            new GermanRule(ACCOUNTING + "RentDueLaw", "GERMANY"),
            new GermanRule(ACCOUNTING + "UtilityStatementLaw", "GERMANY"),
            new GermanRule(ACCOUNTING + "HeatingCostLaw", "GERMANY"));

    private static final ArchRule GERMAN_RULES_ONLY_THROUGH_THE_LAWS = noClasses()
            .that().haveNameNotMatching(LAW_CLASSES.pattern())
            .should(useAGermanRule())
            .because("callers choose the rules of the property's jurisdiction (ADR-033)");

    @Test
    void germanRulesAreUsedOnlyByTheGermanImplementationsOfTheLaws() {
        GERMAN_RULES_ONLY_THROUGH_THE_LAWS.check(PRODUCTION);
    }

    @Test
    void theRuleFindsAClassThatCallsTheThirdWorkingDayItself() {
        JavaClasses bypass = new ClassFileImporter().importClasses(GermanRuleBypass.class);

        assertThat(GERMAN_RULES_ONLY_THROUGH_THE_LAWS.evaluate(bypass).hasViolation()).isTrue();
        assertThat(GERMAN_RULES_ONLY_THROUGH_THE_LAWS.evaluate(bypass).getFailureReport().getDetails())
                .anySatisfy(line -> assertThat(line).contains("WorkingDays.thirdWorkingDay"));
    }

    @Test
    void theRuleSeesTheGermanRulesWhereTheyAreUsedToday() {
        // Guards the rule itself: if the names changed, the check above would pass without checking anything.
        long uses = PRODUCTION.stream().flatMap(c -> c.getAccessesFromSelf().stream())
                .filter(JurisdictionArchitectureTest::isGermanRule).count();
        assertThat(uses).as("uses of the German rules in the law classes").isGreaterThanOrEqualTo(3);
    }

    private static ArchCondition<JavaClass> useAGermanRule() {
        return new ArchCondition<>("use a German rule directly") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                for (JavaAccess<?> access : javaClass.getAccessesFromSelf()) {
                    if (isGermanRule(access)) {
                        events.add(SimpleConditionEvent.satisfied(access, access.getDescription()));
                    }
                }
            }
        };
    }

    private static boolean isGermanRule(JavaAccess<?> access) {
        String owner = access.getTargetOwner().getName();
        String name = access.getTarget().getName();
        return GERMAN_RULES.stream().anyMatch(rule -> rule.owner().equals(owner) && rule.member().equals(name));
    }

    private record GermanRule(String owner, String member) {
    }
}
