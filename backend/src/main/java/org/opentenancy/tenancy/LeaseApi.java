package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.shared.banking.Iban;
import org.opentenancy.shared.banking.ValidIban;
import org.opentenancy.shared.validation.Period;
import org.opentenancy.shared.validation.ValidPeriod;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies of the lease API (requirement 006). */
final class LeaseApi {

    private LeaseApi() {
    }

    /** Fields of the lease itself; the period is validated as {@code startDate}–{@code endDate}. */
    interface LeaseFields {
        LeaseUsage usage();

        LocalDate contractDate();

        LocalDate startDate();

        LocalDate endDate();

        Integer noticePeriodMonths();

        LocalDate handoverOfKeysDate();

        LocalDate moveInDate();

        LocalDate moveOutDate();

        LocalDate keyReturnDate();

        RentType rentType();

        String description();

        LocalDate indexBaseMonth();

        BigDecimal indexBaseValue();

        RentDueRule rentDueRule();

        Integer rentDueDay();

        default LeaseData toData() {
            return new LeaseData(usage(), contractDate(), startDate(), endDate(), noticePeriodMonths(),
                    handoverOfKeysDate(), moveInDate(), moveOutDate(), keyReturnDate(), rentType(),
                    description() == null || description().isBlank() ? null : description().strip(),
                    indexBaseMonth() == null ? null : indexBaseMonth().withDayOfMonth(1), indexBaseValue(),
                    rentDueRule(), rentDueRule() == RentDueRule.LAST_DAY ? null : rentDueDay());
        }
    }

    record LeaseCreateRequest(
            @NotNull Long propertyId,
            @NotEmpty List<@NotNull Long> unitIds,
            @NotNull LeaseUsage usage,
            LocalDate contractDate,
            @NotNull LocalDate startDate,
            LocalDate endDate,
            @Min(0) @Max(24) Integer noticePeriodMonths,
            LocalDate handoverOfKeysDate,
            LocalDate moveInDate,
            LocalDate moveOutDate,
            LocalDate keyReturnDate,
            @NotNull RentType rentType,
            @Size(max = 2000) String description,
            @Schema(description = "Index leases: month of the base index") LocalDate indexBaseMonth,
            @Schema(description = "Index leases: base index value (2020 = 100)")
            @DecimalMin("0.1") @Digits(integer = 4, fraction = 1) BigDecimal indexBaseValue,
            @Schema(description = "Own due date of the rent; empty: third working day in Germany, else the first")
            RentDueRule rentDueRule,
            @Schema(description = "Working day 1-10 or day of the month 1-28") Integer rentDueDay,
            @NotNull List<@Valid @NotNull PartyRequest> parties,
            @NotEmpty List<@Valid @NotNull RentComponentRequest> rentComponents,
            @Valid DepositRequest deposit,
            @Min(0) @Max(20) Integer numberOfPersons,
            @Schema(description = "Stepped rent: the steps after the initial rent (requirement 222)")
            List<@Valid @NotNull RentStepRequest> steps,
            @Schema(description = "Activate the lease directly instead of saving a draft") boolean activate)
            implements LeaseFields {

        @Override
        public String toString() {
            return "LeaseCreateRequest[propertyId=" + propertyId + ", redacted]";
        }
    }

    record LeaseUpdateRequest(
            @NotEmpty List<@NotNull Long> unitIds,
            @NotNull LeaseUsage usage,
            LocalDate contractDate,
            @NotNull LocalDate startDate,
            LocalDate endDate,
            @Min(0) @Max(24) Integer noticePeriodMonths,
            LocalDate handoverOfKeysDate,
            LocalDate moveInDate,
            LocalDate moveOutDate,
            LocalDate keyReturnDate,
            @NotNull RentType rentType,
            @Size(max = 2000) String description,
            @Schema(description = "Index leases: month of the base index") LocalDate indexBaseMonth,
            @Schema(description = "Index leases: base index value (2020 = 100)")
            @DecimalMin("0.1") @Digits(integer = 4, fraction = 1) BigDecimal indexBaseValue,
            @Schema(description = "Own due date of the rent; empty: third working day in Germany, else the first")
            RentDueRule rentDueRule,
            @Schema(description = "Working day 1-10 or day of the month 1-28") Integer rentDueDay,
            @Schema(description = "Stepped rent: the future steps (requirement 222); empty: the future steps are "
                    + "removed; missing: unchanged") List<@Valid @NotNull RentStepRequest> steps,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) implements LeaseFields {

        @Override
        public String toString() {
            return "LeaseUpdateRequest[version=" + version + ", redacted]";
        }
    }

    record VersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    @ValidPeriod
    record PartyRequest(
            @NotNull Long contactId,
            @NotNull PartyRole role,
            LocalDate validFrom,
            LocalDate validTo,
            @Schema(description = "Required for updates") Integer version) implements Period {
    }

    record RentComponentRequest(
            @NotNull RentComponentType type,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @Size(max = 200) String description) {

        RentComponent toComponent() {
            return new RentComponent(type, amount, description == null || description.isBlank() ? null
                    : description.strip());
        }
    }

    /**
     * A step of a stepped rent (§ 557a BGB, requirement 222): from the date on, the base rent is the amount; the other
     * components are those of the term in force the day before. {@code termId} and {@code version} name an existing
     * step.
     */
    record RentStepRequest(
            @NotNull LocalDate validFrom,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2) BigDecimal baseRent,
            @Schema(description = "Existing step to change") Long termId,
            @Schema(description = "Required with termId") Integer version) {
    }

    record RentTermRequest(
            @NotNull LocalDate validFrom,
            @NotNull RentTermReason reason,
            @Size(max = 2000) String justification,
            @NotEmpty List<@Valid @NotNull RentComponentRequest> components,
            @Schema(description = "Required for updates") Integer version) {
    }

    record DepositRequest(
            @NotNull DepositType type,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @Size(max = 200) String institute,
            @ValidIban String accountIban,
            LocalDate receivedDate,
            LocalDate returnedDate,
            @DecimalMin(value = "0.00") @Digits(integer = 10, fraction = 2) BigDecimal returnedAmount,
            @Schema(description = "Cash deposits: paid in 1-3 instalments (§ 551 (2) BGB); default 1") @Min(1) @Max(3)
            Integer instalments,
            @Schema(description = "Required if the lease already has a deposit") Integer version) {

        Deposit toDeposit() {
            return new Deposit(type, amount, institute == null || institute.isBlank() ? null : institute.strip(),
                    Iban.normalize(accountIban == null || accountIban.isBlank() ? null : accountIban), receivedDate,
                    returnedDate, returnedAmount, instalments == null ? 1 : instalments);
        }

        @Override
        public String toString() {
            return "DepositRequest[type=" + type + ", redacted]";
        }
    }

    record OccupancyRequest(
            @NotNull LocalDate validFrom,
            @NotNull @Min(0) @Max(20) Integer numberOfPersons,
            @Schema(description = "Required for updates") Integer version) {
    }

    record LeaseSummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<String> unitNames,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Tenants valid today; all tenants if none is valid today") List<String> tenantNames,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate startDate,
            LocalDate endDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) LeaseStatus status,
            @Schema(description = "Total rent of the term valid today") BigDecimal currentRent) {

        static LeaseSummaryResponse of(LeaseSummary s, LocalDate today) {
            Lease l = s.lease();
            return new LeaseSummaryResponse(l.id(), l.reference(), l.propertyId(), l.propertyName(), s.unitNames(),
                    s.tenantNames(), l.data().startDate(), l.data().endDate(), l.status(today), s.currentRent());
        }

        @Override
        public String toString() {
            return "LeaseSummaryResponse[id=" + id + ", redacted]";
        }
    }

    record LeaseUnitResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String buildingName,
            BigDecimal areaSqm) {
    }

    record PartyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long contactId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String contactName,
            @Schema(requiredMode = RequiredMode.REQUIRED) PartyRole role,
            LocalDate validFrom,
            LocalDate validTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static PartyResponse of(LeaseParty p) {
            return new PartyResponse(p.id(), p.contactId(), p.contactName(), p.role(), p.validFrom(), p.validTo(),
                    p.version());
        }

        @Override
        public String toString() {
            return "PartyResponse[id=" + id + ", redacted]";
        }
    }

    record RentComponentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) RentComponentType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            String description) {
    }

    record RentTermResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            @Schema(description = "The day before the next term; empty for the last term") LocalDate validTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) RentTermReason reason,
            String justification,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<RentComponentResponse> components,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal total,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean current,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static RentTermResponse of(RentTerm t, RentTerm current) {
            return new RentTermResponse(t.id(), t.validFrom(), t.validTo(), t.reason(), t.justification(),
                    t.components().stream().map(c -> new RentComponentResponse(c.type(), c.amount(),
                            c.description())).toList(), t.total(), current != null && current.id() == t.id(),
                    t.version());
        }
    }

    record DepositResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) DepositType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) BigDecimal amount,
            String institute,
            String accountIban,
            LocalDate receivedDate,
            LocalDate returnedDate,
            BigDecimal returnedAmount,
            @Schema(requiredMode = RequiredMode.REQUIRED) int instalments,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        @Override
        public String toString() {
            return "DepositResponse[type=" + type + ", redacted]";
        }
    }

    record OccupancyResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate validFrom,
            LocalDate validTo,
            @Schema(requiredMode = RequiredMode.REQUIRED) int numberOfPersons,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {
    }

    record LeaseResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Archived properties make the lease read-only")
            boolean propertyArchived,
            @Schema(requiredMode = RequiredMode.REQUIRED) LeaseUsage usage,
            LocalDate contractDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate startDate,
            LocalDate endDate,
            Integer noticePeriodMonths,
            LocalDate handoverOfKeysDate,
            LocalDate moveInDate,
            LocalDate moveOutDate,
            LocalDate keyReturnDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) RentType rentType,
            String description,
            LocalDate indexBaseMonth,
            BigDecimal indexBaseValue,
            @Schema(description = "Own due date of the rent; empty: the jurisdiction's default") RentDueRule rentDueRule,
            Integer rentDueDay,
            Instant activatedAt,
            @Schema(requiredMode = RequiredMode.REQUIRED) LeaseStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<LeaseUnitResponse> units,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<PartyResponse> parties,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<RentTermResponse> rentTerms,
            DepositResponse deposit,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<OccupancyResponse> occupancy,
            @Schema(description = "Base rent of the current term per m² of apartments and commercial units")
            BigDecimal baseRentPerSqm,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Residential deposit above three monthly base rents (§ 551 BGB, warning only)")
            boolean depositAboveLimit,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Running lease without a tenant valid today (warning only)")
            boolean noCurrentTenant,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Jurisdiction of the property (requirement 064); legal automatics only for DE")
            Jurisdiction jurisdiction,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static LeaseResponse of(LeaseDetails d, LocalDate today, boolean withIbans) {
            Lease l = d.lease();
            LeaseData data = l.data();
            RentTerm current = d.currentTerm(today);
            DepositResponse deposit = d.deposit() == null ? null : depositResponse(d, withIbans);
            return new LeaseResponse(l.id(), l.reference(), l.propertyId(), l.propertyName(), l.propertyArchived(),
                    data.usage(), data.contractDate(), data.startDate(), data.endDate(), data.noticePeriodMonths(),
                    data.handoverOfKeysDate(), data.moveInDate(), data.moveOutDate(), data.keyReturnDate(),
                    data.rentType(), data.description(), data.indexBaseMonth(), data.indexBaseValue(),
                    data.rentDueRule(), data.rentDueDay(), l.activatedAt(), l.status(today),
                    d.units().stream().map(u -> new LeaseUnitResponse(u.unitId(), u.name(), u.type(),
                            u.buildingName(), u.areaSqm())).toList(),
                    d.parties().stream().map(PartyResponse::of).toList(),
                    d.rentTerms().stream().map(t -> RentTermResponse.of(t, current)).toList(),
                    deposit,
                    d.occupancy().stream().map(o -> new OccupancyResponse(o.id(), o.validFrom(), o.validTo(),
                            o.numberOfPersons(), o.version())).toList(),
                    d.baseRentPerSqm(today), d.depositAboveLimit(), d.noCurrentTenant(today), d.jurisdiction(),
                    l.version());
        }

        private static DepositResponse depositResponse(LeaseDetails d, boolean withIbans) {
            Deposit x = d.deposit().deposit();
            return new DepositResponse(x.type(), x.amount(), x.institute(), Iban.shown(x.accountIban(), withIbans), x.receivedDate(),
                    x.returnedDate(), x.returnedAmount(), x.instalments(), d.deposit().version());
        }

        @Override
        public String toString() {
            return "LeaseResponse[id=" + id + ", redacted]";
        }
    }
}
