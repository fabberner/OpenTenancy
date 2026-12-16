package org.opentenancy.accounting;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.opentenancy.accounting.StatementRepository.CheckAck;
import org.opentenancy.accounting.StatementRepository.StoredWarning;

/**
 * The completeness check before calculating (requirement 148, decision 388): the findings of a trial calculation and
 * of the comparison with the previous period, sorted into the groups of step 2 of the flow with a severity. Errors
 * must be fixed or accepted with a note before the flow continues; warnings and hints may stay. Pure functions, so
 * every case is unit-tested.
 */
final class StatementCompleteness {

    /** The groups of step 2. */
    enum Group {
        /** Bills per cost type against the previous period. */
        BILLS,
        /** Meter readings at the period boundaries and changes of tenant. */
        READINGS,
        /** Numbers of persons where a cost type is split by persons. */
        PERSONS,
        /** Heating: metering service shares or the heating cost calculation. */
        HEATING,
        /** Areas, shares and keys that the allocation needs. */
        KEYS
    }

    enum Severity {
        ERROR,
        WARNING,
        HINT
    }

    /** The prefix of the subjects of accepted errors in the check table, beside the plausibility subjects. */
    static final String SUBJECT_PREFIX = "COMPLETENESS:";

    /** A finding: what, where, how serious; {@code subject} identifies it for accepting with a note. */
    record Finding(Group group, Severity severity, String code, Long unitId, Long leaseId, Long costTypeId,
            Map<String, String> params, List<Long> billIds, String subject, CheckAck accepted) {

        /** An error that is neither fixed nor accepted stops the flow. */
        boolean blocking() {
            return severity == Severity.ERROR && accepted == null;
        }
    }

    private record Rule(Group group, Severity severity) {
    }

    private static final Map<String, Rule> RULES = new LinkedHashMap<>();

    static {
        // Bills (decision 388): a cost type billed last period but not now is an error, a large change a warning.
        RULES.put(StatementPlausibility.COST_MISSING, new Rule(Group.BILLS, Severity.ERROR));
        RULES.put(StatementPlausibility.COST_CHANGE, new Rule(Group.BILLS, Severity.WARNING));
        RULES.put(StatementPlausibility.DUPLICATE_BILL, new Rule(Group.BILLS, Severity.WARNING));
        RULES.put(StatementPlausibility.NO_PREVIOUS, new Rule(Group.BILLS, Severity.HINT));
        // Requirement 174: a running service contract without a bill in the period.
        RULES.put(StatementService.CONTRACT_WITHOUT_BILL, new Rule(Group.BILLS, Severity.WARNING));
        // Readings.
        RULES.put("MISSING_CONSUMPTION", new Rule(Group.READINGS, Severity.ERROR));
        RULES.put("ESTIMATED_CONSUMPTION", new Rule(Group.READINGS, Severity.WARNING));
        // Requirement 213 (decision 603): a reading more than 7 days away from the date it is needed for.
        RULES.put("READING_MISSING", new Rule(Group.READINGS, Severity.ERROR));
        RULES.put("INTERIM_READING_MISSING", new Rule(Group.READINGS, Severity.WARNING));
        RULES.put("ESTIMATES_OVER_25_PERCENT", new Rule(Group.READINGS, Severity.WARNING));
        // Persons.
        RULES.put("MISSING_PERSONS", new Rule(Group.PERSONS, Severity.ERROR));
        RULES.put(StatementPlausibility.PERSONS_MISSING, new Rule(Group.PERSONS, Severity.ERROR));
        // Heating.
        RULES.put("HEATING_SETUP_MISSING", new Rule(Group.HEATING, Severity.ERROR));
        RULES.put("MISSING_EXTERNAL_SHARES", new Rule(Group.HEATING, Severity.ERROR));
        RULES.put(StatementService.EXTERNAL_TOTAL_DIFFERENCE, new Rule(Group.HEATING, Severity.WARNING));
        RULES.put("UNIT_WITHOUT_HEATING_METER", new Rule(Group.HEATING, Severity.WARNING));
        // Requirement 213 (decision 603): oil and pellets are valued from the stock.
        RULES.put("FUEL_STOCK_MISSING", new Rule(Group.HEATING, Severity.ERROR));
        RULES.put("FUEL_ENERGY_MISSING", new Rule(Group.HEATING, Severity.WARNING));
        RULES.put("CO2_MISSING", new Rule(Group.HEATING, Severity.HINT));
        RULES.put("HOT_WATER_FORMULA", new Rule(Group.HEATING, Severity.HINT));
        // Keys.
        RULES.put("MISSING_AREA", new Rule(Group.KEYS, Severity.ERROR));
        RULES.put("MISSING_CO_OWNERSHIP_SHARE", new Rule(Group.KEYS, Severity.ERROR));
        RULES.put("ZERO_BASIS", new Rule(Group.KEYS, Severity.WARNING));
        RULES.put("NO_PARTICIPATING_UNITS", new Rule(Group.KEYS, Severity.WARNING));
    }

    /** Codes that are not about completeness (e.g. the prepayments before the accounting start). */
    private static final Set<String> IGNORED = Set.of("PREPAYMENTS_FROM_LEASE");

    private StatementCompleteness() {
    }

    /** The findings of the warnings, with the accepted ones marked; unknown codes are left out. */
    static List<Finding> findings(Collection<StoredWarning> warnings, Collection<CheckAck> acks) {
        Map<String, CheckAck> accepted = new LinkedHashMap<>();
        acks.forEach(a -> accepted.put(a.subject(), a));
        Map<String, Finding> findings = new LinkedHashMap<>();
        for (StoredWarning w : warnings) {
            Rule rule = RULES.get(w.code());
            if (rule == null || IGNORED.contains(w.code())) {
                continue;
            }
            String subject = subject(w);
            findings.putIfAbsent(subject, new Finding(rule.group(), rule.severity(), w.code(), w.unitId(),
                    w.leaseId(), w.costTypeId(), w.params() == null ? Map.of() : w.params(),
                    w.billIds() == null ? List.of() : w.billIds(), subject,
                    rule.severity() == Severity.ERROR ? accepted.get(subject) : null));
        }
        List<Finding> sorted = new ArrayList<>(findings.values());
        sorted.sort(java.util.Comparator.comparing(Finding::group).thenComparing(Finding::severity));
        return sorted;
    }

    /** The subject of a finding: code and the record it is about (a missing reading: also meter and date). */
    static String subject(StoredWarning w) {
        Map<String, String> params = w.params() == null ? Map.of() : w.params();
        return SUBJECT_PREFIX + w.code() + ":" + (w.unitId() == null ? "" : "u" + w.unitId())
                + (w.leaseId() == null ? "" : "l" + w.leaseId())
                + (w.costTypeId() == null ? "" : "c" + w.costTypeId())
                + (params.containsKey("contractId") ? "k" + params.get("contractId") : "")
                + (params.containsKey("meterId") ? "m" + params.get("meterId") : "")
                + (params.containsKey("date") && "READING_MISSING".equals(w.code()) ? "d" + params.get("date") : "");
    }
}
