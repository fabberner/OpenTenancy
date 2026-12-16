package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.tenancy.LeasePartsRepository.VersionedDeposit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Derived status, deposit cap and rent per m² of leases (requirement 006), with hand-calculated examples. */
class LeaseRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
        "false, 2020-01-01, -,          DRAFT",
        "true,  2026-11-19, -,          FUTURE",
        "true,  2026-11-18, -,          ACTIVE",
        "true,  2020-01-01, 2026-11-18, TERMINATED",
        "true,  2020-01-01, 2026-12-31, TERMINATED",
        "true,  2020-01-01, 2026-11-17, ENDED",
    })
    void statusIsDerivedFromActivationAndPeriodWithInclusiveEnds(boolean activated, LocalDate start, LocalDate end,
            LeaseStatus expected) {
        assertThat(LeaseStatus.of(activated, start, end, TODAY)).isEqualTo(expected);
    }

    @Test
    void residentialDepositAboveThreeMonthlyBaseRentsOfTheInitialTermIsWarned() {
        // Base rent 780.00 → cap 3 × 780.00 = 2,340.00; the later increase to 820.00 does not raise it.
        List<RentTerm> terms = List.of(
                term(1, "2019-04-01", "2023-03-31", "780.00", "180.00"),
                term(2, "2023-04-01", null, "820.00", "180.00"));

        assertThat(details(LeaseUsage.RESIDENTIAL, terms, "2340.00").depositAboveLimit()).isFalse();
        assertThat(details(LeaseUsage.RESIDENTIAL, terms, "2340.01").depositAboveLimit()).isTrue();
        assertThat(details(LeaseUsage.COMMERCIAL, terms, "9999.00").depositAboveLimit()).isFalse();
        assertThat(details(LeaseUsage.RESIDENTIAL, terms, null).depositAboveLimit()).isFalse();
    }

    @Test
    void baseRentPerSqmUsesTheCurrentTermAndOnlyApartmentsAndCommercialUnits() {
        // 820.00 ÷ 72.50 m² = 11.3103… → 11.31; the parking space has no area and is ignored.
        List<RentTerm> terms = List.of(
                term(1, "2019-04-01", "2023-03-31", "780.00", "180.00"),
                term(2, "2023-04-01", null, "820.00", "180.00"));
        LeaseDetails details = details(LeaseUsage.RESIDENTIAL, terms, null);

        assertThat(details.currentTerm(TODAY).id()).isEqualTo(2);
        assertThat(details.baseRentPerSqm(TODAY)).isEqualByComparingTo("11.31");
        assertThat(details.currentTerm(LocalDate.of(2020, 1, 1)).id()).isEqualTo(1);
        assertThat(details.currentTerm(LocalDate.of(2019, 1, 1)).id()).isEqualTo(1);
        assertThat(details.rentTerms().get(1).total()).isEqualByComparingTo("1000.00");
    }

    @Test
    void runningLeaseWithoutCurrentTenantIsWarned() {
        LeaseParty movedOut = new LeaseParty(1, 3, "Alt, Anna", PartyRole.TENANT, null, LocalDate.of(2026, 6, 30), 0);
        LeaseParty guarantor = new LeaseParty(2, 4, "Berg, Ben", PartyRole.GUARANTOR, null, null, 0);
        LeaseDetails details = new LeaseDetails(lease(LeaseUsage.RESIDENTIAL), List.of(), List.of(movedOut, guarantor),
                List.of(), null, List.of());

        assertThat(details.noCurrentTenant(TODAY)).isTrue();
        assertThat(details.noCurrentTenant(LocalDate.of(2026, 6, 30))).isFalse();
    }

    private static LeaseDetails details(LeaseUsage usage, List<RentTerm> terms, String deposit) {
        VersionedDeposit versioned = deposit == null ? null : new VersionedDeposit(
                new Deposit(DepositType.CASH, new BigDecimal(deposit), null, null, null, null, null), 0);
        List<LeaseUnit> units = List.of(
                new LeaseUnit(1, "WE 01", "APARTMENT", "Haus A", new BigDecimal("72.50")),
                new LeaseUnit(2, "TG 01", "PARKING_SPACE", "Haus A", null));
        return new LeaseDetails(lease(usage), units, List.of(), terms, versioned, List.of());
    }

    private static Lease lease(LeaseUsage usage) {
        LeaseData data = new LeaseData(usage, null, LocalDate.of(2019, 4, 1), null, 3, null, null, null, null,
                RentType.STANDARD, null, null, null, null, null);
        return new Lease(1, 1, "Lindenhof", false, "M-000001", data, Instant.EPOCH, 0);
    }

    private static RentTerm term(long id, String from, String to, String baseRent, String prepayment) {
        return new RentTerm(id, LocalDate.parse(from), to == null ? null : LocalDate.parse(to),
                id == 1 ? RentTermReason.INITIAL : RentTermReason.AGREEMENT, null,
                List.of(new RentComponent(RentComponentType.BASE_RENT, new BigDecimal(baseRent), null),
                        new RentComponent(RentComponentType.UTILITY_PREPAYMENT, new BigDecimal(prepayment), null)), 0);
    }
}
