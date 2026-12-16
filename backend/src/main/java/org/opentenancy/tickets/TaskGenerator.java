package org.opentenancy.tickets;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The tasks the program should have for known deadlines (requirement 017, decision 51). Pure: the facts come in, the
 * desired tasks go out; {@code TaskService} reconciles them with the stored ones. A desired task exists from 30 days
 * before its due date on; its source key contains the dates it depends on, so a changed date gives a new task and
 * the old one is closed.
 */
final class TaskGenerator {

    /** Generated tasks appear this many days before they are due. */
    static final int VISIBLE_DAYS = 30;

    private TaskGenerator() {
    }

    /** Days before the end of validity of a document when its renewal task appears. */
    static final int DOCUMENT_RENEWAL_DAYS = 60;

    /** Days after the move-in within which the landlord confirms it (§ 19 (3) BMG). */
    static final int LANDLORD_CONFIRMATION_DAYS = 14;

    record StatementDeadlineFact(long propertyId, String propertyName, LocalDate periodFrom, LocalDate periodTo,
            LocalDate deadline, boolean done) {
    }

    record CalibrationFact(long meterId, String officialId, long propertyId, Long unitId, LocalDate calibratedUntil) {
    }

    /**
     * A recurring inspection (requirement 175): due on the last inspection plus the interval, without a last
     * inspection on the day it was planned; visible {@code leadDays} before.
     */
    record InspectionFact(long inspectionId, String name, long propertyId, Long unitId, Long componentId,
            LocalDate lastDate, LocalDate plannedOn, int intervalMonths, int leadDays, Long responsibleUserId) {

        LocalDate due() {
            return lastDate == null ? plannedOn : lastDate.plusMonths(intervalMonths);
        }
    }

    record LeaseEndFact(long leaseId, String reference, long propertyId, LocalDate endDate) {
    }

    record ConsentFact(long increaseId, long leaseId, String reference, long propertyId, LocalDate deadline) {
    }

    record SubsidyFact(long unitId, String unitName, long propertyId, LocalDate bindingUntil) {
    }

    /** A document with a validity that needs renewing (energy certificate, insurance policy). */
    record DocumentExpiryFact(long documentId, String fileName, long propertyId, Long unitId, Long leaseId,
            LocalDate validUntil) {
    }

    /** A lease of subsidized apartments whose WBS check shows warnings (requirement 048). */
    record WbsCheckFact(long leaseId, String reference, long propertyId, LocalDate checkDate) {
    }

    /** A lease with a move-in date and no landlord confirmation yet (decision 177). */
    record ConfirmationFact(long leaseId, String reference, long propertyId, LocalDate moveInDate) {
    }

    /** A granted sublease permission with an end (decision 176). */
    record PermissionEndFact(long permissionId, long leaseId, String reference, long propertyId, LocalDate validTo) {
    }

    /** The fixed interest of a loan ends (requirement 070). */
    record FixedInterestFact(long loanId, String label, long propertyId, LocalDate fixedUntil) {
    }

    /** The last day of notice of a service contract (requirement 174, decision 475). */
    record ContractNoticeFact(long contractId, String label, long propertyId, LocalDate lastNoticeDay) {
    }

    /**
     * The active budget of a community does not continue: no house money is charged from January of {@code year}
     * on (requirement 215, decision 105).
     */
    record BudgetMissingFact(long communityId, String communityName, long propertyId, int year) {
    }

    record Facts(List<StatementDeadlineFact> statementDeadlines, List<CalibrationFact> calibrations,
            List<InspectionFact> inspections, List<LeaseEndFact> leaseEnds, List<ConsentFact> consents,
            List<SubsidyFact> subsidies, List<DocumentExpiryFact> documentExpiries, List<WbsCheckFact> wbsChecks,
            List<ConfirmationFact> confirmations, List<PermissionEndFact> permissionEnds,
            List<FixedInterestFact> fixedInterestEnds, List<ContractNoticeFact> contractNotices,
            List<BudgetMissingFact> budgetsMissing) {

        Facts(List<StatementDeadlineFact> statementDeadlines, List<CalibrationFact> calibrations,
                List<InspectionFact> inspections, List<LeaseEndFact> leaseEnds, List<ConsentFact> consents,
                List<SubsidyFact> subsidies, List<DocumentExpiryFact> documentExpiries, List<WbsCheckFact> wbsChecks,
                List<ConfirmationFact> confirmations, List<PermissionEndFact> permissionEnds,
                List<FixedInterestFact> fixedInterestEnds, List<ContractNoticeFact> contractNotices) {
            this(statementDeadlines, calibrations, inspections, leaseEnds, consents, subsidies, documentExpiries,
                    wbsChecks, confirmations, permissionEnds, fixedInterestEnds, contractNotices, List.of());
        }

        Facts(List<StatementDeadlineFact> statementDeadlines, List<CalibrationFact> calibrations,
                List<InspectionFact> inspections, List<LeaseEndFact> leaseEnds, List<ConsentFact> consents,
                List<SubsidyFact> subsidies, List<DocumentExpiryFact> documentExpiries, List<WbsCheckFact> wbsChecks,
                List<ConfirmationFact> confirmations, List<PermissionEndFact> permissionEnds,
                List<FixedInterestFact> fixedInterestEnds) {
            this(statementDeadlines, calibrations, inspections, leaseEnds, consents, subsidies, documentExpiries,
                    wbsChecks, confirmations, permissionEnds, fixedInterestEnds, List.of(), List.of());
        }

        Facts(List<StatementDeadlineFact> statementDeadlines, List<CalibrationFact> calibrations,
                List<InspectionFact> inspections, List<LeaseEndFact> leaseEnds, List<ConsentFact> consents,
                List<SubsidyFact> subsidies, List<DocumentExpiryFact> documentExpiries, List<WbsCheckFact> wbsChecks,
                List<ConfirmationFact> confirmations, List<PermissionEndFact> permissionEnds) {
            this(statementDeadlines, calibrations, inspections, leaseEnds, consents, subsidies, documentExpiries,
                    wbsChecks, confirmations, permissionEnds, List.of(), List.of(), List.of());
        }

        Facts(List<StatementDeadlineFact> statementDeadlines, List<CalibrationFact> calibrations,
                List<InspectionFact> inspections, List<LeaseEndFact> leaseEnds, List<ConsentFact> consents,
                List<SubsidyFact> subsidies, List<DocumentExpiryFact> documentExpiries, List<WbsCheckFact> wbsChecks) {
            this(statementDeadlines, calibrations, inspections, leaseEnds, consents, subsidies, documentExpiries,
                    wbsChecks, List.of(), List.of(), List.of(), List.of(), List.of());
        }

        Facts(List<StatementDeadlineFact> statementDeadlines, List<CalibrationFact> calibrations,
                List<InspectionFact> inspections, List<LeaseEndFact> leaseEnds, List<ConsentFact> consents,
                List<SubsidyFact> subsidies, List<DocumentExpiryFact> documentExpiries) {
            this(statementDeadlines, calibrations, inspections, leaseEnds, consents, subsidies, documentExpiries,
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }

        Facts(List<StatementDeadlineFact> statementDeadlines, List<CalibrationFact> calibrations,
                List<InspectionFact> inspections, List<LeaseEndFact> leaseEnds, List<ConsentFact> consents,
                List<SubsidyFact> subsidies) {
            this(statementDeadlines, calibrations, inspections, leaseEnds, consents, subsidies, List.of(), List.of(),
                    List.of(), List.of(), List.of(), List.of(), List.of());
        }
    }

    /** A task the program should have. */
    record Desired(String sourceKey, TaskKind kind, TaskType type, String subject, LocalDate dueDate,
            Long propertyId, Long unitId, Long leaseId, Long componentId, Long serviceContractId, Long inspectionId,
            Long assigneeId) {

        Desired(String sourceKey, TaskKind kind, TaskType type, String subject, LocalDate dueDate, Long propertyId,
                Long unitId, Long leaseId, Long componentId) {
            this(sourceKey, kind, type, subject, dueDate, propertyId, unitId, leaseId, componentId, null, null,
                    null);
        }

        Desired(String sourceKey, TaskKind kind, TaskType type, String subject, LocalDate dueDate, Long propertyId,
                Long unitId, Long leaseId, Long componentId, Long serviceContractId) {
            this(sourceKey, kind, type, subject, dueDate, propertyId, unitId, leaseId, componentId,
                    serviceContractId, null, null);
        }
    }

    static List<Desired> desired(Facts facts, LocalDate today) {
        List<Desired> tasks = new ArrayList<>();
        for (StatementDeadlineFact f : facts.statementDeadlines()) {
            LocalDate due = f.deadline().minusMonths(3);
            if (!f.done() && visible(due, today)) {
                tasks.add(new Desired("STATEMENT_DEADLINE:" + f.propertyId() + ":" + f.periodFrom(),
                        TaskKind.STATEMENT_DEADLINE, TaskType.DEADLINE, f.propertyName() + " " + period(f), due,
                        f.propertyId(), null, null, null));
            }
        }
        for (CalibrationFact f : facts.calibrations()) {
            LocalDate due = f.calibratedUntil().minusMonths(3);
            if (visible(due, today)) {
                tasks.add(new Desired("METER_CALIBRATION:" + f.meterId() + ":" + f.calibratedUntil(),
                        TaskKind.METER_CALIBRATION, TaskType.DEADLINE, f.officialId(), due, f.propertyId(), f.unitId(),
                        null, null));
            }
        }
        for (InspectionFact f : facts.inspections()) {
            // Requirement 175 (decision 467): from the lead time of the inspection on, until it is completed.
            LocalDate due = f.due();
            if (!today.isBefore(due.minusDays(f.leadDays()))) {
                tasks.add(new Desired("INSPECTION:" + f.inspectionId() + ":" + due, TaskKind.INSPECTION,
                        TaskType.MAINTENANCE, f.name(), due, f.propertyId(), f.unitId(), null, f.componentId(), null,
                        f.inspectionId(), f.responsibleUserId()));
            }
        }
        for (LeaseEndFact f : facts.leaseEnds()) {
            LocalDate due = f.endDate().minusMonths(1);
            if (visible(due, today) && !today.isAfter(f.endDate().plusDays(VISIBLE_DAYS))) {
                tasks.add(new Desired("LEASE_END:" + f.leaseId() + ":" + f.endDate(), TaskKind.LEASE_END,
                        TaskType.DEADLINE, f.reference(), due, f.propertyId(), null, f.leaseId(), null));
            }
        }
        for (ConsentFact f : facts.consents()) {
            if (visible(f.deadline(), today)) {
                tasks.add(new Desired("CONSENT_DEADLINE:" + f.increaseId(), TaskKind.CONSENT_DEADLINE,
                        TaskType.DEADLINE, f.reference(), f.deadline(), f.propertyId(), null, f.leaseId(), null));
            }
        }
        for (DocumentExpiryFact f : facts.documentExpiries()) {
            // Renewal reminder 60 days before the end of validity (decision 138).
            LocalDate due = f.validUntil().minusDays(DOCUMENT_RENEWAL_DAYS);
            if (visible(due, today) && !today.isAfter(f.validUntil())) {
                tasks.add(new Desired("DOCUMENT_EXPIRY:" + f.documentId() + ":" + f.validUntil(),
                        TaskKind.DOCUMENT_EXPIRY, TaskType.DEADLINE, f.fileName(), due, f.propertyId(), f.unitId(),
                        f.leaseId(), null));
            }
        }
        for (SubsidyFact f : facts.subsidies()) {
            LocalDate due = f.bindingUntil().minusMonths(6);
            if (visible(due, today) && !today.isAfter(f.bindingUntil())) {
                tasks.add(new Desired("SUBSIDY_BINDING:" + f.unitId() + ":" + f.bindingUntil(),
                        TaskKind.SUBSIDY_BINDING, TaskType.DEADLINE, f.unitName(), due, f.propertyId(), f.unitId(),
                        null, null));
            }
            if (today.isAfter(f.bindingUntil())) {
                // The binding ended: the management or an owner confirms it (decision 143).
                tasks.add(new Desired("SUBSIDY_END_CONFIRM:" + f.unitId() + ":" + f.bindingUntil(),
                        TaskKind.SUBSIDY_END_CONFIRM, TaskType.DEADLINE, f.unitName(), f.bindingUntil().plusDays(1),
                        f.propertyId(), f.unitId(), null, null));
            }
        }
        for (WbsCheckFact f : facts.wbsChecks()) {
            // Warnings of the WBS check, due on the check date (decision 141).
            if (visible(f.checkDate(), today)) {
                tasks.add(new Desired("WBS_CHECK:" + f.leaseId(), TaskKind.WBS_CHECK, TaskType.DEADLINE,
                        f.reference(), f.checkDate(), f.propertyId(), null, f.leaseId(), null));
            }
        }
        for (ConfirmationFact f : facts.confirmations()) {
            // Within two weeks after the move-in (§ 19 (3) BMG, decision 177); closes when a confirmation exists.
            LocalDate due = f.moveInDate().plusDays(LANDLORD_CONFIRMATION_DAYS);
            if (visible(due, today)) {
                tasks.add(new Desired("LANDLORD_CONFIRMATION_DUE:" + f.leaseId() + ":" + f.moveInDate(),
                        TaskKind.LANDLORD_CONFIRMATION_DUE, TaskType.DEADLINE, f.reference(), due, f.propertyId(),
                        null, f.leaseId(), null));
            }
        }
        for (PermissionEndFact f : facts.permissionEnds()) {
            if (visible(f.validTo(), today) && !today.isAfter(f.validTo())) {
                tasks.add(new Desired("SUBLEASE_PERMISSION_END:" + f.permissionId() + ":" + f.validTo(),
                        TaskKind.SUBLEASE_PERMISSION_END, TaskType.DEADLINE, f.reference(), f.validTo(),
                        f.propertyId(), null, f.leaseId(), null));
            }
        }
        for (FixedInterestFact f : facts.fixedInterestEnds()) {
            // Six months before the fixed interest ends: time to compare offers (decision 235).
            LocalDate due = f.fixedUntil().minusMonths(6);
            if (visible(due, today) && !today.isAfter(f.fixedUntil())) {
                tasks.add(new Desired("LOAN_FIXED_INTEREST_END:" + f.loanId() + ":" + f.fixedUntil(),
                        TaskKind.LOAN_FIXED_INTEREST_END, TaskType.DEADLINE, f.label(), due, f.propertyId(), null,
                        null, null));
            }
        }
        for (ContractNoticeFact f : facts.contractNotices()) {
            // Due on the last day of notice, visible 30 days before (decision 475).
            if (visible(f.lastNoticeDay(), today) && !today.isAfter(f.lastNoticeDay())) {
                tasks.add(new Desired("CONTRACT_NOTICE:" + f.contractId() + ":" + f.lastNoticeDay(),
                        TaskKind.CONTRACT_NOTICE, TaskType.DEADLINE, f.label(), f.lastNoticeDay(), f.propertyId(),
                        null, null, null, f.contractId()));
            }
        }
        for (BudgetMissingFact f : facts.budgetsMissing()) {
            // Due on 31 December of the budget year, listed from 1 December; stays open (overdue) until the budget
            // of the next year is activated (decision 612).
            LocalDate due = LocalDate.of(f.year() - 1, 12, 31);
            if (visible(due, today)) {
                tasks.add(new Desired("BUDGET_MISSING:" + f.communityId() + ":" + f.year(), TaskKind.BUDGET_MISSING,
                        TaskType.DEADLINE, f.communityName() + " " + f.year(), due, f.propertyId(), null, null,
                        null));
            }
        }
        return tasks;
    }

    private static boolean visible(LocalDate due, LocalDate today) {
        return !today.isBefore(due.minusDays(VISIBLE_DAYS));
    }

    /** "2025" for a calendar year, otherwise "2025/2026". */
    private static String period(StatementDeadlineFact f) {
        boolean calendarYear = f.periodFrom().getDayOfYear() == 1 && f.periodTo().equals(
                f.periodFrom().withDayOfYear(f.periodFrom().lengthOfYear()));
        return calendarYear ? String.valueOf(f.periodFrom().getYear())
                : f.periodFrom().getYear() + "/" + f.periodTo().getYear();
    }
}
