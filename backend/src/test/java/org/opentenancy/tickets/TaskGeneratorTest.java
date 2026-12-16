package org.opentenancy.tickets;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.tickets.TaskGenerator.CalibrationFact;
import org.opentenancy.tickets.TaskGenerator.InspectionFact;
import org.opentenancy.tickets.TaskGenerator.ConsentFact;
import org.opentenancy.tickets.TaskGenerator.Desired;
import org.opentenancy.tickets.TaskGenerator.DocumentExpiryFact;
import org.opentenancy.tickets.TaskGenerator.Facts;
import org.opentenancy.tickets.TaskGenerator.LeaseEndFact;
import org.opentenancy.tickets.TaskGenerator.StatementDeadlineFact;
import org.opentenancy.tickets.TaskGenerator.SubsidyFact;
import org.opentenancy.tickets.TaskGenerator.WbsCheckFact;
import org.junit.jupiter.api.Test;

/** Reference examples of {@code phase-4.md} and the rules of requirement 017. */
class TaskGeneratorTest {

    @Test
    void statementDeadlineThreeMonthsBeforeUntilSent() {
        StatementDeadlineFact open = new StatementDeadlineFact(7, "Wohnanlage Lindenhof", date("2025-01-01"),
                date("2025-12-31"), date("2026-12-31"), false);

        // Due 30 Sep 2026, visible from 31 Aug 2026.
        assertThat(desired(statement(open), "2026-08-30")).isEmpty();
        Desired task = desired(statement(open), "2026-08-31").getFirst();
        assertThat(task.dueDate()).isEqualTo(date("2026-09-30"));
        assertThat(task.subject()).isEqualTo("Wohnanlage Lindenhof 2025");
        assertThat(task.sourceKey()).isEqualTo("STATEMENT_DEADLINE:7:2025-01-01");
        assertThat(task.kind()).isEqualTo(TaskKind.STATEMENT_DEADLINE);

        StatementDeadlineFact done = new StatementDeadlineFact(7, "Wohnanlage Lindenhof", date("2025-01-01"),
                date("2025-12-31"), date("2026-12-31"), true);
        assertThat(desired(statement(done), "2026-10-01")).isEmpty();

        StatementDeadlineFact shifted = new StatementDeadlineFact(7, "Lindenhof", date("2025-07-01"),
                date("2026-06-30"), date("2027-06-30"), false);
        assertThat(desired(statement(shifted), "2027-03-30").getFirst().subject()).isEqualTo("Lindenhof 2025/2026");
    }

    @Test
    void meterCalibrationThreeMonthsBefore() {
        Facts facts = new Facts(List.of(), List.of(new CalibrationFact(12, "KW-00012", 7, 21L, date("2026-12-31"))),
                List.of(), List.of(), List.of(), List.of());

        Desired task = desired(facts, "2026-09-01").getFirst();
        assertThat(task.dueDate()).isEqualTo(date("2026-09-30"));
        assertThat(task.subject()).isEqualTo("KW-00012");
        assertThat(task.unitId()).isEqualTo(21L);
        // An expired calibration stays a task.
        assertThat(desired(facts, "2027-02-01")).hasSize(1);
    }

    @Test
    void inspectionByIntervalFromTheLastInspectionWithItsLeadTime() {
        // Requirement 175: last inspection 15 Mar 2026, yearly, lead time 30 days → due 15 Mar 2027, visible from
        // 13 Feb 2027, for the responsible user 9.
        InspectionFact smokeAlarms = new InspectionFact(5, "Rauchwarnmelder", 7, null, 3L, date("2026-03-15"),
                date("2025-01-01"), 12, 30, 9L);
        Facts facts = new Facts(List.of(), List.of(), List.of(smokeAlarms), List.of(), List.of(), List.of());

        assertThat(desired(facts, "2027-02-12")).isEmpty();
        Desired task = desired(facts, "2027-02-13").getFirst();
        assertThat(task.dueDate()).isEqualTo(date("2027-03-15"));
        assertThat(task.sourceKey()).isEqualTo("INSPECTION:5:2027-03-15");
        assertThat(task.kind()).isEqualTo(TaskKind.INSPECTION);
        assertThat(task.type()).isEqualTo(TaskType.MAINTENANCE);
        assertThat(task.componentId()).isEqualTo(3L);
        assertThat(task.inspectionId()).isEqualTo(5L);
        assertThat(task.assigneeId()).isEqualTo(9L);
        // Overdue inspections stay until they are completed.
        assertThat(desired(facts, "2027-06-01")).hasSize(1);
    }

    @Test
    void anInspectionNeverDoneIsDueOnTheDayItWasPlannedAndTheLeadTimeIsItsOwn() {
        InspectionFact trees = new InspectionFact(6, "Baumkontrolle", 7, null, null, null, date("2026-12-06"), 12,
                0, null);
        Facts facts = new Facts(List.of(), List.of(), List.of(trees), List.of(), List.of(), List.of());

        assertThat(desired(facts, "2026-12-05")).isEmpty();
        assertThat(desired(facts, "2026-12-06").getFirst().sourceKey()).isEqualTo("INSPECTION:6:2026-12-06");
        assertThat(trees.due()).isEqualTo(date("2026-12-06"));
        InspectionFact done = new InspectionFact(6, "Baumkontrolle", 7, null, null, date("2026-12-10"),
                date("2026-12-06"), 12, 0, null);
        assertThat(done.due()).isEqualTo(date("2027-12-10"));
    }

    @Test
    void leaseEndOneMonthBeforeAndSomeDaysAfter() {
        Facts facts = new Facts(List.of(), List.of(), List.of(),
                List.of(new LeaseEndFact(3, "M-000003", 7, date("2026-12-31"))), List.of(), List.of());

        // Due 30 Nov 2026, visible from 31 Oct 2026 until 30 days after the end.
        assertThat(desired(facts, "2026-10-30")).isEmpty();
        Desired task = desired(facts, "2026-10-31").getFirst();
        assertThat(task.dueDate()).isEqualTo(date("2026-11-30"));
        assertThat(task.leaseId()).isEqualTo(3L);
        assertThat(desired(facts, "2027-01-30")).hasSize(1);
        assertThat(desired(facts, "2027-01-31")).isEmpty();
    }

    @Test
    void consentDeadlineAndSubsidyBinding() {
        Facts facts = new Facts(List.of(), List.of(), List.of(), List.of(),
                List.of(new ConsentFact(4, 2, "M-000002", 7, date("2026-12-31"))),
                List.of(new SubsidyFact(9, "WE 02", 7, date("2031-12-31"))));

        assertThat(desired(facts, "2026-12-01")).extracting(Desired::kind).containsExactly(TaskKind.CONSENT_DEADLINE);
        // Subsidy binding: due 30 Jun 2031, visible from 31 May 2031 until the end of the binding.
        Desired subsidy = desired(facts, "2031-06-01").stream().filter(d -> d.kind() == TaskKind.SUBSIDY_BINDING)
                .findFirst().orElseThrow();
        assertThat(subsidy.dueDate()).isEqualTo(date("2031-06-30"));
        assertThat(subsidy.subject()).isEqualTo("WE 02");
        assertThat(desired(facts, "2032-01-01")).extracting(Desired::kind)
                .doesNotContain(TaskKind.SUBSIDY_BINDING);
    }

    @Test
    void fixedInterestEndSixMonthsBefore() {
        // Requirement 070, decision 235: the fixed interest of a loan ends on 30 June 2027; due 30 December 2026.
        Facts facts = new Facts(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(),
                List.of(new TaskGenerator.FixedInterestFact(3, "Sparkasse 4711", 7, date("2027-06-30"))));

        Desired task = desired(facts, "2026-12-30").getFirst();
        assertThat(task.kind()).isEqualTo(TaskKind.LOAN_FIXED_INTEREST_END);
        assertThat(task.dueDate()).isEqualTo(date("2026-12-30"));
        assertThat(task.subject()).isEqualTo("Sparkasse 4711");
        assertThat(desired(facts, "2027-07-01")).isEmpty();
    }

    @Test
    void budgetMissingInDecemberUntilTheNextBudgetIsActive() {
        // Requirement 215, decisions 105 and 612: the budget 2026 does not continue; due 31 December 2026, listed
        // from 1 December 2026, still listed (overdue) in January 2027.
        Facts facts = budgetMissing(new TaskGenerator.BudgetMissingFact(4, "WEG Ahornweg 5", 7, 2027));

        assertThat(desired(facts, "2026-11-30")).isEmpty();
        Desired task = desired(facts, "2026-12-01").getFirst();
        assertThat(task.kind()).isEqualTo(TaskKind.BUDGET_MISSING);
        assertThat(task.type()).isEqualTo(TaskType.DEADLINE);
        assertThat(task.dueDate()).isEqualTo(date("2026-12-31"));
        assertThat(task.sourceKey()).isEqualTo("BUDGET_MISSING:4:2027");
        assertThat(task.subject()).isEqualTo("WEG Ahornweg 5 2027");
        assertThat(task.propertyId()).isEqualTo(7L);
        assertThat(desired(facts, "2027-01-15")).extracting(Desired::sourceKey)
                .containsExactly("BUDGET_MISSING:4:2027");
        // A continuing budget gives no fact and so no task.
        assertThat(desired(budgetMissing(), "2026-12-01")).isEmpty();
    }

    private static Facts budgetMissing(TaskGenerator.BudgetMissingFact... facts) {
        return new Facts(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(facts));
    }

    @Test
    void contractNoticeOnTheLastDayOfNotice() {
        // Requirement 174, decision 475: last day of notice 30 September 2027, visible from 31 August 2027.
        Facts facts = new Facts(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(),
                List.of(new TaskGenerator.ContractNoticeFact(4, "Hausmeisterdienst (Kramer)", 7,
                        date("2027-09-30"))));

        assertThat(desired(facts, "2027-08-30")).isEmpty();
        Desired task = desired(facts, "2027-08-31").getFirst();
        assertThat(task.kind()).isEqualTo(TaskKind.CONTRACT_NOTICE);
        assertThat(task.dueDate()).isEqualTo(date("2027-09-30"));
        assertThat(task.serviceContractId()).isEqualTo(4L);
        assertThat(task.sourceKey()).isEqualTo("CONTRACT_NOTICE:4:2027-09-30");
        assertThat(desired(facts, "2027-10-01")).isEmpty();
    }

    @Test
    void documentRenewalSixtyDaysBeforeTheEndOfValidity() {
        Facts facts = new Facts(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new DocumentExpiryFact(5, "Energieausweis.pdf", 7, null, null, date("2027-06-30"))));

        // Due 1 May 2027 (60 days before), visible from 1 April until the end of validity.
        assertThat(desired(facts, "2027-03-31")).isEmpty();
        Desired renewal = desired(facts, "2027-04-01").getFirst();
        assertThat(renewal.kind()).isEqualTo(TaskKind.DOCUMENT_EXPIRY);
        assertThat(renewal.dueDate()).isEqualTo(date("2027-05-01"));
        assertThat(renewal.subject()).isEqualTo("Energieausweis.pdf");
        assertThat(renewal.propertyId()).isEqualTo(7L);
        assertThat(desired(facts, "2027-07-01")).isEmpty();
    }

    @Test
    void subsidyEndConfirmationFromTheDayAfterTheBinding() {
        Facts facts = new Facts(List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new SubsidyFact(9, "WE 02", 7, date("2031-12-31"))));

        assertThat(desired(facts, "2031-12-31")).extracting(Desired::kind)
                .doesNotContain(TaskKind.SUBSIDY_END_CONFIRM);
        Desired confirm = desired(facts, "2032-01-01").getFirst();
        assertThat(confirm.kind()).isEqualTo(TaskKind.SUBSIDY_END_CONFIRM);
        assertThat(confirm.dueDate()).isEqualTo(date("2032-01-01"));
        assertThat(confirm.sourceKey()).isEqualTo("SUBSIDY_END_CONFIRM:9:2031-12-31");
        assertThat(confirm.unitId()).isEqualTo(9L);
        // Stays until confirmed (the unit is then no longer a fact).
        assertThat(desired(facts, "2033-06-01")).hasSize(1);
    }

    @Test
    void wbsCheckDueOnTheCheckDate() {
        Facts facts = new Facts(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new WbsCheckFact(2, "M-000002", 7, date("2027-03-15"))));

        assertThat(desired(facts, "2027-02-12")).isEmpty();
        Desired check = desired(facts, "2027-02-13").getFirst();
        assertThat(check.kind()).isEqualTo(TaskKind.WBS_CHECK);
        assertThat(check.dueDate()).isEqualTo(date("2027-03-15"));
        assertThat(check.leaseId()).isEqualTo(2L);
        assertThat(check.sourceKey()).isEqualTo("WBS_CHECK:2");
    }

    private static Facts statement(StatementDeadlineFact fact) {
        return new Facts(List.of(fact), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static List<Desired> desired(Facts facts, String today) {
        return TaskGenerator.desired(facts, date(today));
    }

    private static LocalDate date(String value) {
        return LocalDate.parse(value);
    }
}
