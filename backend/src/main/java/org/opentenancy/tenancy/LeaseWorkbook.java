package org.opentenancy.tenancy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.shared.importing.Validated;
import org.opentenancy.tenancy.LeaseApi.DepositRequest;
import org.opentenancy.tenancy.LeaseApi.LeaseCreateRequest;
import org.opentenancy.tenancy.LeaseApi.PartyRequest;
import org.opentenancy.tenancy.LeaseApi.RentComponentRequest;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;

/**
 * Leases from the property workbook (requirement 156): a residential lease of standard rent with its tenants, rent,
 * prepayments and cash deposit, created and activated with the validation of the lease form.
 */
@Component
public class LeaseWorkbook {

    /** A row of the leases sheet with the ids found for its property, units and tenants. */
    public record LeaseRow(long propertyId, List<Long> unitIds, List<Long> tenantIds, LocalDate start, LocalDate end,
            BigDecimal baseRent, BigDecimal utilityPrepayment, BigDecimal heatingPrepayment, BigDecimal deposit,
            Integer noticeMonths, Integer persons) {

        @Override
        public String toString() {
            return "LeaseRow[propertyId=" + propertyId + ", redacted]";
        }
    }

    private final LeaseService leases;
    private final Validator validator;

    LeaseWorkbook(LeaseService leases, Validator validator) {
        this.leases = leases;
        this.validator = validator;
    }

    public long create(LeaseRow row) {
        List<RentComponentRequest> rent = new ArrayList<>();
        add(rent, RentComponentType.BASE_RENT, row.baseRent());
        add(rent, RentComponentType.UTILITY_PREPAYMENT, row.utilityPrepayment());
        add(rent, RentComponentType.HEATING_PREPAYMENT, row.heatingPrepayment());
        DepositRequest deposit = row.deposit() == null ? null
                : new DepositRequest(DepositType.CASH, row.deposit(), null, null, null, null, null, null, null);
        LeaseCreateRequest request = Validated.check(validator, new LeaseCreateRequest(row.propertyId(),
                row.unitIds(), LeaseUsage.RESIDENTIAL, null, row.start(), row.end(),
                row.noticeMonths() != null ? row.noticeMonths() : 3, null, null, null, null, RentType.STANDARD, null,
                null, null, null, null,
                row.tenantIds().stream().map(id -> new PartyRequest(id, PartyRole.TENANT, null, null, null)).toList(),
                rent, deposit, row.persons(), null, true));
        return leases.create(request).lease().id();
    }

    private static void add(List<RentComponentRequest> rent, RentComponentType type, BigDecimal amount) {
        if (amount != null && amount.signum() > 0) {
            rent.add(new RentComponentRequest(type, amount, null));
        }
    }
}
