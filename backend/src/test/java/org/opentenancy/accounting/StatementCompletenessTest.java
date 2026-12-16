package org.opentenancy.accounting;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Locale;

import org.opentenancy.accounting.StatementCompleteness.Finding;
import org.opentenancy.accounting.StatementCompleteness.Group;
import org.opentenancy.accounting.StatementCompleteness.Severity;
import org.opentenancy.accounting.StatementRepository.CheckAck;
import org.opentenancy.accounting.StatementRepository.StoredWarning;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

/** The completeness check sorts the findings and lets accepted errors pass (requirement 148, decision 388). */
class StatementCompletenessTest {

    @Test
    void sortsFindingsIntoGroupsWithTheirSeverity() {
        List<Finding> findings = StatementCompleteness.findings(List.of(
                new StoredWarning("MISSING_PERSONS", null, 12L, 3L),
                new StoredWarning(StatementPlausibility.COST_CHANGE, null, null, 4L, "PLAUSIBILITY",
                        Map.of("percent", "25"), List.of(), "COST_CHANGE:4"),
                new StoredWarning(StatementPlausibility.COST_MISSING, null, null, 5L, "PLAUSIBILITY", Map.of(),
                        List.of(), "COST_MISSING:5"),
                new StoredWarning("ESTIMATED_CONSUMPTION", 7L, 12L, 6L),
                new StoredWarning("HEATING_SETUP_MISSING", null, null, 8L),
                new StoredWarning("PREPAYMENTS_FROM_LEASE", null, 12L, null)), List.of());

        assertThat(findings).extracting(Finding::group, Finding::severity, Finding::code).containsExactly(
                org.assertj.core.groups.Tuple.tuple(Group.BILLS, Severity.ERROR, StatementPlausibility.COST_MISSING),
                org.assertj.core.groups.Tuple.tuple(Group.BILLS, Severity.WARNING, StatementPlausibility.COST_CHANGE),
                org.assertj.core.groups.Tuple.tuple(Group.READINGS, Severity.WARNING, "ESTIMATED_CONSUMPTION"),
                org.assertj.core.groups.Tuple.tuple(Group.PERSONS, Severity.ERROR, "MISSING_PERSONS"),
                org.assertj.core.groups.Tuple.tuple(Group.HEATING, Severity.ERROR, "HEATING_SETUP_MISSING"));
        assertThat(findings).filteredOn(Finding::blocking).hasSize(3);
        assertThat(findings.get(1).params()).containsEntry("percent", "25");
    }

    @Test
    void anErrorAcceptedWithANoteNoLongerBlocks() {
        StoredWarning persons = new StoredWarning("MISSING_PERSONS", null, 12L, 3L);
        String subject = StatementCompleteness.subject(persons);
        assertThat(subject).isEqualTo("COMPLETENESS:MISSING_PERSONS:l12c3");

        Finding finding = StatementCompleteness.findings(List.of(persons),
                List.of(new CheckAck(subject, "Vacant all year", "Mia", Instant.now()))).getFirst();

        assertThat(finding.accepted().note()).isEqualTo("Vacant all year");
        assertThat(finding.blocking()).isFalse();
    }

    /**
     * Requirement 213 (decision 603): a missing reading and a missing fuel stock are errors that block step 2 until
     * accepted with a note; the subject of a missing reading names the meter and the date.
     */
    @Test
    void missingReadingsAndFuelStockBlockUntilAccepted() {
        StoredWarning reading = new StoredWarning("READING_MISSING", 7L, null, null, null,
                Map.of("meterId", "77", "meter", "WZ-03", "date", "2027-06-30", "kind", "CHANGE"), null, null);
        StoredWarning otherDate = new StoredWarning("READING_MISSING", 7L, null, null, null,
                Map.of("meterId", "77", "meter", "WZ-03", "date", "2027-12-31", "kind", "END"), null, null);
        StoredWarning stock = new StoredWarning("FUEL_STOCK_MISSING", null, null, 4L);
        assertThat(StatementCompleteness.subject(reading)).isEqualTo("COMPLETENESS:READING_MISSING:u7m77d2027-06-30");

        List<Finding> open = StatementCompleteness.findings(List.of(reading, otherDate, stock), List.of());
        assertThat(open).extracting(Finding::group, Finding::severity, Finding::code).containsExactly(
                org.assertj.core.groups.Tuple.tuple(Group.READINGS, Severity.ERROR, "READING_MISSING"),
                org.assertj.core.groups.Tuple.tuple(Group.READINGS, Severity.ERROR, "READING_MISSING"),
                org.assertj.core.groups.Tuple.tuple(Group.HEATING, Severity.ERROR, "FUEL_STOCK_MISSING"));
        assertThat(open).allMatch(Finding::blocking);

        List<Finding> accepted = StatementCompleteness.findings(List.of(reading, otherDate, stock), List.of(
                new CheckAck(StatementCompleteness.subject(reading), "Tenant moved out without handover", "Mia",
                        Instant.now()),
                new CheckAck(StatementCompleteness.subject(stock), "Tank not measured", "Mia", Instant.now())));
        assertThat(accepted).filteredOn(Finding::blocking).extracting(f -> f.params().get("date"))
                .containsExactly("2027-12-31");
    }

    @Test
    void theLetterLinksTheExplanationOnlyForTenantsWithPortalAccess() {
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("statement.layout.portalHelp", Locale.GERMANY, "Erklärt im Portal: {0}");
        StatementLetters letters = new StatementLetters(null, null, messages, "https://verwaltung.example/");

        org.opentenancy.shared.language.DocumentLanguage.run(
                org.opentenancy.shared.language.Language.DE, () -> {
                    assertThat(letters.portalHelp(true))
                            .isEqualTo("Erklärt im Portal: https://verwaltung.example/portal/help/portal-utility-statement");
                    assertThat(letters.portalHelp(false)).isNull();
                });
    }
}
