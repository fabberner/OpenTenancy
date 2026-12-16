package org.opentenancy.finance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.opentenancy.finance.TaxOverviewRepository.PaidBill;
import org.opentenancy.finance.TaxOverviewRepository.Received;
import org.opentenancy.finance.TaxOverviewRepository.Share;
import org.opentenancy.finance.TaxOverviewService.Kind;
import org.opentenancy.finance.TaxOverviewService.Line;
import org.opentenancy.finance.TaxOverviewService.TaxOverview;
import org.opentenancy.jurisdiction.LegalAreaNotCoveredException;
import org.junit.jupiter.api.Test;

/**
 * The tax overview with a hand-calculated example (requirement 071), year 2026:
 *
 * <pre>
 * Rent       750.00 Dec 2025 rent paid 05.01.2026 (due 03.12.2025: not within the 10 days, so 2026)
 *          + 750.00 Jan 2026 rent paid 05.01.2026
 *          + 750.00 Jan 2026 rent paid 28.12.2025 (both dates within the 10 days: year due, 2026)
 *            (Jan 2027 rent paid 29.12.2026 belongs to 2027)                              = 2,250.00
 * Prepayments 200.00, back payment 150.00, the deposit 2,000.00 is no income           income 2,600.00
 * Loan interest of the organization's loan 500.00 (300.00 of the co-owner's loan not)       500.00
 * Property tax 400.00 paid 15.02.2026                                                       400.00
 * Maintenance 3,000.00 paid 2025 over 3 years: 1,000.00; 1,000.00 paid 2026 over 3: 333.33 1,333.33
 * Depreciation (400,000 − 100,000) × 2 % = 6,000.00; modernization 10,000.00 × 2 % = 200.00 6,200.00
 *                                                                                expenses 8,433.33
 * Result 2,600.00 − 8,433.33 = −5,833.33
 * </pre>
 */
class TaxOverviewServiceTest {

    private static final long PROPERTY = 1;
    private static final long OWNER = 9;

    @Test
    void organizationWithoutOwner() {
        TaxOverview overview = service("DE", List.of()).overview(2026, PROPERTY, null);

        Map<Kind, BigDecimal> lines = amounts(overview);
        assertThat(lines.get(Kind.RENT)).isEqualByComparingTo("2250.00");
        assertThat(lines.get(Kind.PREPAYMENTS)).isEqualByComparingTo("200.00");
        assertThat(lines.get(Kind.STATEMENT_BALANCES)).isEqualByComparingTo("150.00");
        assertThat(lines.get(Kind.OTHER_INCOME)).isEqualByComparingTo("0.00");
        assertThat(lines.get(Kind.LOAN_INTEREST)).isEqualByComparingTo("500.00");
        assertThat(lines.get(Kind.PROPERTY_TAX)).isEqualByComparingTo("400.00");
        assertThat(lines.get(Kind.OPERATING_COSTS)).isEqualByComparingTo("0.00");
        assertThat(lines.get(Kind.MAINTENANCE)).isEqualByComparingTo("1333.33");
        assertThat(lines.get(Kind.DEPRECIATION)).isEqualByComparingTo("6200.00");
        assertThat(overview.totalIncome()).isEqualByComparingTo("2600.00");
        assertThat(overview.totalExpenses()).isEqualByComparingTo("8433.33");
        assertThat(overview.result()).isEqualByComparingTo("-5833.33");
        assertThat(overview.unpaidBills()).isEqualTo(1);
        assertThat(overview.buildings()).extracting(TaxOverviewService.BuildingDepreciation::missing)
                .containsExactly(false, true);
    }

    /**
     * The co-owner with half of the property: half of the property's amounts, and only the interest of their own
     * loan. Rent 1,125.00 + prepayments 100.00 + back payment 75.00 = 1,300.00; interest 300.00, property tax
     * 200.00, maintenance 500.00 + 166.67 (333.33 ÷ 2, rounded), depreciation 3,000.00 + 5,000.00 × 2 % = 3,100.00;
     * expenses 4,266.67, result −2,966.67.
     */
    @Test
    void coOwnerByShare() {
        List<Share> shares = List.of(new Share(OWNER, 1, 2, null, null), new Share(10, 1, 2, null, null));
        TaxOverview overview = service("DE", shares).overview(2026, PROPERTY, OWNER);

        Map<Kind, BigDecimal> lines = amounts(overview);
        assertThat(lines.get(Kind.RENT)).isEqualByComparingTo("1125.00");
        assertThat(lines.get(Kind.LOAN_INTEREST)).isEqualByComparingTo("300.00");
        assertThat(lines.get(Kind.MAINTENANCE)).isEqualByComparingTo("666.67");
        assertThat(lines.get(Kind.DEPRECIATION)).isEqualByComparingTo("3100.00");
        assertThat(overview.totalIncome()).isEqualByComparingTo("1300.00");
        assertThat(overview.totalExpenses()).isEqualByComparingTo("4266.67");
        assertThat(overview.result()).isEqualByComparingTo("-2966.67");
        assertThat(overview.ownerName()).isEqualTo("Olga Owner");
    }

    @Test
    void sharesCountOnTheDayOfThePayment() {
        // The owner bought half on 1 July: the rent of March is not theirs, the rent of August half.
        List<Share> shares = List.of(new Share(OWNER, 1, 2, LocalDate.of(2026, 7, 1), null));
        assertThat(TaxOverviewService.share(new BigDecimal("750.00"), shares, OWNER, LocalDate.of(2026, 3, 4)))
                .isEqualByComparingTo("0.00");
        assertThat(TaxOverviewService.share(new BigDecimal("750.00"), shares, OWNER, LocalDate.of(2026, 8, 4)))
                .isEqualByComparingTo("375.00");
        assertThat(TaxOverviewService.share(new BigDecimal("750.00"), shares, null, LocalDate.of(2026, 3, 4)))
                .isEqualByComparingTo("750.00");
    }

    /**
     * Sale during the year (requirement 213, decisions 601 and 602). Building acquired 01.03.2015, 450,000.00 incl.
     * incidental costs, land 90,000.00, completed 1972: 2 %, 7,200.00 a year. A and B own 1/2 each since 2015; A
     * sells to C with transfer on 15.04.2026 (A's ownership ends 14.04.2026). Modernization 20,000.00 paid on
     * 10.03.2025: 400.00 a year.
     *
     * <pre>
     * A (seller)  Jan–Apr 4 × 1/2 = 2   7,200.00 × 2 ÷ 12 = 1,200.00   400.00 × 2 ÷ 12 = 66.67
     * B           Jan–Dec 12 × 1/2 = 6  7,200.00 × 6 ÷ 12 = 3,600.00   400.00 × 6 ÷ 12 = 200.00
     * C (buyer)   own purchase, not calculated: 0.00 with the hint; modernization paid before the transfer: 0.00
     * Transfer on 1 July instead: A Jan–Jun 6 × 1/2 = 3 → 1,800.00. 2027: A 0.00.
     * </pre>
     */
    @Test
    void saleSplitsDepreciationByMonths() {
        long a = 21;
        long b = 22;
        long c = 23;
        LocalDate transfer = LocalDate.of(2026, 4, 15);
        List<Share> shares = List.of(new Share(a, 1, 2, LocalDate.of(2015, 3, 1), transfer.minusDays(1)),
                new Share(b, 1, 2, LocalDate.of(2015, 3, 1), null), new Share(c, 1, 2, transfer, null));
        TaxOverviewService service = saleService(shares, transfer, c);

        assertThat(depreciation(service.overview(2026, PROPERTY, a))).containsExactly(
                Map.entry("Haus", new BigDecimal("1200.00")), Map.entry("MODERNIZATION", new BigDecimal("66.67")));
        assertThat(depreciation(service.overview(2026, PROPERTY, b))).containsExactly(
                Map.entry("Haus", new BigDecimal("3600.00")), Map.entry("MODERNIZATION", new BigDecimal("200.00")));
        TaxOverview buyer = service.overview(2026, PROPERTY, c);
        assertThat(depreciation(buyer)).isEmpty();
        assertThat(buyer.buildings().getFirst().amount()).isEqualByComparingTo("0.00");
        assertThat(buyer.buildings().getFirst().ownAcquisitionDate()).isEqualTo(transfer);
        assertThat(service.overview(2026, PROPERTY, a).buildings().getFirst().ownAcquisitionDate()).isNull();
        // The organization's overview is unchanged: full amounts.
        assertThat(depreciation(service.overview(2026, PROPERTY, null))).containsExactly(
                Map.entry("Haus", new BigDecimal("7200.00")), Map.entry("MODERNIZATION", new BigDecimal("400.00")));
        // 2027: A has no months left.
        assertThat(depreciation(service.overview(2027, PROPERTY, a))).isEmpty();
        assertThat(amounts(service.overview(2027, PROPERTY, a)).get(Kind.DEPRECIATION)).isEqualByComparingTo("0.00");

        // Transfer on 1 July: A's last day is 30 June, January to June count.
        LocalDate july = LocalDate.of(2026, 7, 1);
        TaxOverviewService julyService = saleService(List.of(
                new Share(a, 1, 2, LocalDate.of(2015, 3, 1), july.minusDays(1)),
                new Share(b, 1, 2, LocalDate.of(2015, 3, 1), null), new Share(c, 1, 2, july, null)), july, c);
        assertThat(depreciation(julyService.overview(2026, PROPERTY, a))).containsEntry("Haus",
                new BigDecimal("1800.00"));
    }

    /** A modernization paid after the buyer's transfer is shared by the buyer's months (decision 602). */
    @Test
    void modernizationAfterTheTransferIsTheBuyers() {
        long c = 23;
        LocalDate transfer = LocalDate.of(2026, 4, 15);
        List<Share> shares = List.of(new Share(c, 1, 2, transfer, null));
        TaxOverviewService service = new TaxOverviewService(new SaleRepository(shares, transfer, c,
                LocalDate.of(2026, 5, 2)), new FakeLoans());
        // 20,000.00 × 2 % = 400.00; C April to December 9 × 1/2 = 4.5: 400.00 × 4.5 ÷ 12 = 150.00.
        assertThat(depreciation(service.overview(2026, PROPERTY, c))).containsExactly(
                Map.entry("MODERNIZATION", new BigDecimal("150.00")));
    }

    private static TaxOverviewService saleService(List<Share> shares, LocalDate transfer, long buyer) {
        return new TaxOverviewService(new SaleRepository(shares, transfer, buyer, LocalDate.of(2025, 3, 10)),
                new FakeLoans());
    }

    private static Map<String, BigDecimal> depreciation(TaxOverview overview) {
        Map<String, BigDecimal> result = new java.util.LinkedHashMap<>();
        overview.lines().stream().filter(l -> l.kind() == Kind.DEPRECIATION).flatMap(l -> l.items().stream())
                .forEach(i -> result.put(i.text(), i.amount()));
        return result;
    }

    @Test
    void onlyForGermanProperties() {
        TaxOverviewService service = service("AT", List.of());
        assertThatThrownBy(() -> service.overview(2026, PROPERTY, null))
                .isInstanceOf(LegalAreaNotCoveredException.class);
    }

    private static Map<Kind, BigDecimal> amounts(TaxOverview overview) {
        return overview.lines().stream().collect(Collectors.toMap(Line::kind, Line::amount));
    }

    private static TaxOverviewService service(String country, List<Share> shares) {
        return new TaxOverviewService(new FakeRepository(country, shares), new FakeLoans());
    }

    private static Received rent(String booked, String due, String component, String amount) {
        return new Received(LocalDate.parse(booked), LocalDate.parse(due), "RENT", component, new BigDecimal(amount),
                "M-1");
    }

    private static PaidBill bill(String paid, String invoice, String category, String amount, Integer spread) {
        return new PaidBill(1, paid == null ? null : LocalDate.parse(paid), LocalDate.parse(invoice), "Cost",
                category, new BigDecimal(amount), spread, null);
    }

    private static final class FakeRepository extends TaxOverviewRepository {

        private final String country;
        private final List<Share> shares;

        FakeRepository(String country, List<Share> shares) {
            super(null);
            this.country = country;
            this.shares = shares;
        }

        @Override
        Optional<PropertyInfo> property(long id) {
            return Optional.of(new PropertyInfo(id, "Lindenhof", country));
        }

        @Override
        Optional<String> contactName(long id) {
            return Optional.of("Olga Owner");
        }

        @Override
        List<Share> propertyShares(long propertyId) {
            return shares;
        }

        @Override
        List<Received> received(long propertyId, LocalDate from, LocalDate to) {
            assertThat(from).isEqualTo("2025-12-22");
            assertThat(to).isEqualTo("2027-01-10");
            return List.of(
                    rent("2025-12-28", "2026-01-05", "BASE_RENT", "750.00"),
                    rent("2026-01-05", "2025-12-03", "BASE_RENT", "750.00"),
                    rent("2026-01-05", "2026-01-05", "BASE_RENT", "750.00"),
                    rent("2026-03-04", "2026-03-04", "UTILITY_PREPAYMENT", "200.00"),
                    new Received(LocalDate.parse("2026-06-10"), LocalDate.parse("2026-06-01"), "STATEMENT_BALANCE",
                            null, new BigDecimal("150.00"), "M-1"),
                    new Received(LocalDate.parse("2026-02-01"), LocalDate.parse("2026-01-05"), "DEPOSIT", null,
                            new BigDecimal("2000.00"), "M-1"),
                    rent("2026-12-29", "2027-01-05", "BASE_RENT", "750.00"));
        }

        @Override
        List<PaidBill> bills(long propertyId, LocalDate until) {
            return List.of(
                    bill("2025-05-01", "2025-04-20", "MAINTENANCE", "3000.00", 3),
                    bill("2026-02-01", "2026-01-20", "MAINTENANCE", "1000.00", 3),
                    bill("2026-02-15", "2026-01-10", "PROPERTY_TAX", "400.00", null),
                    bill("2025-12-20", "2025-12-01", "OPERATING_COSTS", "600.00", null),
                    bill(null, "2026-11-01", "OPERATING_COSTS", "90.00", null),
                    bill("2026-07-01", "2026-06-15", "DEPRECIABLE", "10000.00", null));
        }

        @Override
        List<Transfer> saleTransfers(long propertyId) {
            return List.of();
        }

        @Override
        List<BuildingData> buildings(long propertyId) {
            return List.of(
                    new BuildingData(1, "Haus A", 1990, new Depreciation.Data(LocalDate.of(2020, 1, 1),
                            new BigDecimal("400000.00"), new BigDecimal("100000.00"), 1990, null, null), 0),
                    new BuildingData(2, "Haus B", 1925, null, null));
        }
    }

    /** The property of the sale example: one building with data, one modernization bill, one recorded sale. */
    private static final class SaleRepository extends TaxOverviewRepository {

        private final List<Share> shares;
        private final LocalDate transfer;
        private final long buyer;
        private final LocalDate modernizationPaid;

        SaleRepository(List<Share> shares, LocalDate transfer, long buyer, LocalDate modernizationPaid) {
            super(null);
            this.shares = shares;
            this.transfer = transfer;
            this.buyer = buyer;
            this.modernizationPaid = modernizationPaid;
        }

        @Override
        Optional<PropertyInfo> property(long id) {
            return Optional.of(new PropertyInfo(id, "Lindenhof", "DE"));
        }

        @Override
        Optional<String> contactName(long id) {
            return Optional.of("Owner " + id);
        }

        @Override
        List<Share> propertyShares(long propertyId) {
            return shares;
        }

        @Override
        List<Received> received(long propertyId, LocalDate from, LocalDate to) {
            return List.of();
        }

        @Override
        List<PaidBill> bills(long propertyId, LocalDate until) {
            return List.of(bill(modernizationPaid.toString(), modernizationPaid.minusDays(5).toString(),
                    "DEPRECIABLE", "20000.00", null));
        }

        @Override
        List<Transfer> saleTransfers(long propertyId) {
            return List.of(new Transfer(buyer, transfer));
        }

        @Override
        List<BuildingData> buildings(long propertyId) {
            return List.of(new BuildingData(1, "Haus", 1972, new Depreciation.Data(LocalDate.of(2015, 3, 1),
                    new BigDecimal("450000.00"), new BigDecimal("90000.00"), 1972, null, null), 0));
        }
    }

    private static final class FakeLoans extends LoanQuery {

        FakeLoans() {
            super(null);
        }

        @Override
        public List<Instalment> instalments(Collection<Long> propertyIds, LocalDate from, LocalDate to) {
            return List.of(
                    new Instalment(1, PROPERTY, null, LocalDate.of(2026, 2, 1), new BigDecimal("500.00"),
                            new BigDecimal("400.00"), "Sparkasse 4711"),
                    new Instalment(2, PROPERTY, OWNER, LocalDate.of(2026, 2, 1), new BigDecimal("300.00"),
                            new BigDecimal("100.00"), "Volksbank 1"));
        }
    }
}
