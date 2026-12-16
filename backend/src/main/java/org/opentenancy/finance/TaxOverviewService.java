package org.opentenancy.finance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.opentenancy.finance.TaxOverviewRepository.BuildingData;
import org.opentenancy.finance.TaxOverviewRepository.PaidBill;
import org.opentenancy.finance.TaxOverviewRepository.PropertyInfo;
import org.opentenancy.finance.TaxOverviewRepository.Received;
import org.opentenancy.finance.TaxOverviewRepository.Share;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.FieldValidationException;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The tax overview of a property, an owner and a year (requirement 071, decisions 237-240): income and expenses by
 * the date of payment, grouped like the "Anlage V", with depreciation and spread maintenance.
 *
 * <ul>
 *   <li>Income: money received on charges of the property's leases; deposits are no income.</li>
 *   <li>Rent paid and due within the 10 days around the turn of the year belongs to the year it is due in
 *       (recurring payments, § 11 EStG); applied to rent charges only.</li>
 *   <li>Expenses: paid bills by the tax category of their cost type; modernization (Herstellungskosten) is
 *       depreciated, maintenance may be spread over 2-5 years; loan interest by the due date of the instalments of
 *       the owner's loans.</li>
 *   <li>Co-owners: the property's amounts by the ownership share on the day of the payment; loans belong to their
 *       owner (decision 238).</li>
 *   <li>Depreciation of a co-owner (requirement 213, decisions 601 and 602): by the months they owned in the year,
 *       each with its highest share; a buyer from a recorded sale after the acquisition of the building data gets
 *       nothing from them (their own purchase price is not recorded), nor from modernization paid before their
 *       transfer.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
class TaxOverviewService {

    /** Days around the turn of the year for recurring payments (§ 11 (1) sentence 2 EStG). */
    static final int RECURRING_DAYS = 10;

    private final TaxOverviewRepository repository;
    private final LoanQuery loans;

    TaxOverviewService(TaxOverviewRepository repository, LoanQuery loans) {
        this.repository = repository;
        this.loans = loans;
    }

    enum Kind {
        RENT,
        PREPAYMENTS,
        STATEMENT_BALANCES,
        OTHER_INCOME,
        LOAN_INTEREST,
        FINANCING_COSTS,
        PROPERTY_TAX,
        OPERATING_COSTS,
        MAINTENANCE,
        MANAGEMENT,
        INSURANCE,
        OTHER,
        DEPRECIATION;

        boolean income() {
            return ordinal() <= OTHER_INCOME.ordinal();
        }
    }

    /** One amount behind a line, for the drill-down. */
    @Schema(name = "TaxItem")
    record Item(LocalDate date, String text, BigDecimal amount) {

        @Override
        public String toString() {
            return "Item[date=" + date + ", redacted]";
        }
    }

    @Schema(name = "TaxLine")
    record Line(Kind kind, BigDecimal amount, List<Item> items) {
    }

    /**
     * The depreciation of a building; {@code missing} without data; {@code ownAcquisitionDate}: the owner bought
     * after the acquisition of the data (decision 602), their own purchase is not calculated.
     */
    @Schema(name = "TaxBuildingDepreciation")
    record BuildingDepreciation(long buildingId, String buildingName, Depreciation.Data data, BigDecimal basis,
            BigDecimal rate, BigDecimal suggestedRate, BigDecimal amount, boolean missing, Integer version,
            LocalDate ownAcquisitionDate) {
    }

    record TaxOverview(int year, long propertyId, String propertyName, Long ownerId, String ownerName,
            List<Line> lines, List<BuildingDepreciation> buildings, BigDecimal totalIncome, BigDecimal totalExpenses,
            BigDecimal result, int unpaidBills) {
    }

    TaxOverview overview(int year, long propertyId, Long ownerId) {
        PropertyInfo property = repository.property(propertyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Jurisdiction.of(property.countryCode()).require(LegalArea.TAX);
        String ownerName = ownerId == null ? null : repository.contactName(ownerId)
                .orElseThrow(() -> new FieldValidationException("ownerId", "ContactExists"));
        List<Share> shares = repository.propertyShares(propertyId);
        Map<Kind, List<Item>> items = new LinkedHashMap<>();
        for (Kind kind : Kind.values()) {
            items.put(kind, new ArrayList<>());
        }
        LocalDate first = LocalDate.of(year, 1, 1);
        LocalDate last = LocalDate.of(year, 12, 31);
        // Income, with the recurring payments around the turn of the year.
        for (Received r : repository.received(propertyId, first.minusDays(RECURRING_DAYS),
                last.plusDays(RECURRING_DAYS))) {
            if (!belongsTo(r, year) || "DEPOSIT".equals(r.chargeType())) {
                continue;
            }
            BigDecimal amount = share(r.amount(), shares, ownerId, r.bookingDate());
            items.get(incomeKind(r)).add(new Item(r.bookingDate(), Objects.toString(r.reference(), ""), amount));
        }
        // A co-owner's depreciation follows their months of the year (decision 601); without owner or recorded
        // shares the full amounts count, as before.
        boolean byMonths = ownerId != null && !shares.isEmpty();
        List<Depreciation.Holding> holdings = shares.stream().filter(s -> byMonths && s.ownerContactId() == ownerId)
                .map(s -> new Depreciation.Holding(s.numerator(), s.denominator(), s.validFrom(), s.validTo()))
                .toList();
        List<TaxOverviewRepository.Transfer> transfers = byMonths ? repository.saleTransfers(propertyId).stream()
                .filter(t -> t.buyerContactId() == ownerId).toList() : List.of();
        List<BuildingData> buildingData = repository.buildings(propertyId);
        LocalDate firstAcquisition = buildingData.stream().map(BuildingData::data).filter(Objects::nonNull)
                .map(Depreciation.Data::acquisitionDate).findFirst().orElse(null);
        LocalDate modernizationTransfer = boughtAfter(transfers, firstAcquisition);
        // Bills by tax category and payment date; modernization goes into the depreciation.
        BigDecimal modernization = BigDecimal.ZERO;
        int unpaid = 0;
        for (PaidBill bill : repository.bills(propertyId, last)) {
            if (bill.paidDate() == null) {
                if (bill.invoiceDate().getYear() == year) {
                    unpaid++;
                }
                continue;
            }
            String text = bill.costTypeName() + (bill.vendorName() == null ? "" : " · " + bill.vendorName());
            switch (bill.taxCategory()) {
                case "DEPRECIABLE" -> {
                    if (!byMonths) {
                        modernization = modernization.add(share(bill.amount(), shares, ownerId, bill.paidDate()));
                    } else if (modernizationTransfer == null || !bill.paidDate().isBefore(modernizationTransfer)) {
                        // Decision 602: modernization paid before a buyer's transfer is not theirs.
                        modernization = modernization.add(bill.amount());
                    }
                }
                case "MAINTENANCE" -> {
                    BigDecimal part = Depreciation.spreadPart(bill.amount(), bill.paidDate().getYear(),
                            bill.spreadYears(), year);
                    if (part.signum() != 0) {
                        items.get(Kind.MAINTENANCE).add(new Item(bill.paidDate(), text
                                + (bill.spreadYears() == null ? "" : " (1/" + bill.spreadYears() + ")"),
                                share(part, shares, ownerId, bill.paidDate())));
                    }
                }
                default -> {
                    if (bill.paidDate().getYear() == year) {
                        items.get(expenseKind(bill.taxCategory())).add(new Item(bill.paidDate(), text,
                                share(bill.amount(), shares, ownerId, bill.paidDate())));
                    }
                }
            }
        }
        // Interest of the owner's loans (the organization's without owner).
        for (LoanQuery.Instalment i : loans.instalments(Set.of(propertyId), first, last)) {
            if (Objects.equals(i.ownerContactId(), ownerId) && i.interest().signum() != 0) {
                items.get(Kind.LOAN_INTEREST).add(new Item(i.dueDate(), i.label(), i.interest()));
            }
        }
        // Depreciation per building; modernization with the rate of the first building with data.
        List<BuildingDepreciation> buildings = new ArrayList<>();
        BigDecimal modernizationRate = null;
        for (BuildingData b : buildingData) {
            if (b.data() == null) {
                buildings.add(new BuildingDepreciation(b.buildingId(), b.name(), null, null, null,
                        Depreciation.suggestedRate(b.yearOfConstruction()), BigDecimal.ZERO.setScale(2), true, null,
                        null));
                continue;
            }
            LocalDate ownAcquisition = boughtAfter(transfers, b.data().acquisitionDate());
            BigDecimal amount;
            if (!byMonths) {
                amount = share(Depreciation.ofYear(b.data(), year, BigDecimal.ZERO), shares, ownerId, last);
            } else if (ownAcquisition != null || year < b.data().acquisitionDate().getYear()) {
                amount = BigDecimal.ZERO.setScale(2);
            } else {
                amount = Depreciation.ofOwner(Depreciation.yearly(b.data(), BigDecimal.ZERO),
                        Depreciation.monthsShare(holdings, year, b.data().acquisitionDate()));
            }
            if (modernizationRate == null) {
                modernizationRate = Depreciation.rate(b.data());
            }
            buildings.add(new BuildingDepreciation(b.buildingId(), b.name(), b.data(), Depreciation.basis(b.data()),
                    Depreciation.rate(b.data()), Depreciation.suggestedRate(b.data().completionYear()), amount, false,
                    b.version(), ownAcquisition));
            if (amount.signum() != 0) {
                items.get(Kind.DEPRECIATION).add(new Item(last, b.name(), amount));
            }
        }
        if (modernization.signum() != 0) {
            BigDecimal rate = modernizationRate == null ? Depreciation.suggestedRate(null) : modernizationRate;
            BigDecimal yearly = modernization.multiply(rate).divide(BigDecimal.valueOf(100), 10,
                    RoundingMode.HALF_UP);
            BigDecimal amount = byMonths
                    ? Depreciation.ofOwner(yearly, Depreciation.monthsShare(holdings, year, null))
                    : yearly.setScale(2, RoundingMode.HALF_UP);
            if (amount.signum() != 0) {
                items.get(Kind.DEPRECIATION).add(new Item(last, "MODERNIZATION", amount));
            }
        }
        List<Line> lines = items.entrySet().stream().map(e -> new Line(e.getKey(), e.getValue().stream()
                .map(Item::amount).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP),
                List.copyOf(e.getValue()))).toList();
        BigDecimal income = lines.stream().filter(l -> l.kind().income()).map(Line::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal expenses = lines.stream().filter(l -> !l.kind().income()).map(Line::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new TaxOverview(year, propertyId, property.name(), ownerId, ownerName, lines, buildings, income,
                expenses, income.subtract(expenses), unpaid);
    }

    /**
     * The owner's first transfer as buyer from a recorded sale after the acquisition of the building data (decision
     * 602); null if they did not buy after it (e.g. owners from the start, or heirs entered by hand).
     */
    private static LocalDate boughtAfter(List<TaxOverviewRepository.Transfer> transfers, LocalDate acquisition) {
        return transfers.stream().map(TaxOverviewRepository.Transfer::transferDate)
                .filter(d -> acquisition == null || d.isAfter(acquisition)).min(LocalDate::compareTo).orElse(null);
    }

    /**
     * Recurring rent paid and due within the 10 days around a turn of the year counts to the year it is due in
     * (§ 11 (1) sentence 2 EStG, both dates in the short period); everything else to the year it was received.
     */
    static boolean belongsTo(Received r, int year) {
        if ("RENT".equals(r.chargeType()) && r.bookingDate().getYear() != r.dueDate().getYear()
                && aroundTurnOfYear(r.bookingDate()) && aroundTurnOfYear(r.dueDate())) {
            return r.dueDate().getYear() == year;
        }
        return r.bookingDate().getYear() == year;
    }

    private static boolean aroundTurnOfYear(LocalDate day) {
        return day.getDayOfYear() <= RECURRING_DAYS || day.getDayOfYear() > day.lengthOfYear() - RECURRING_DAYS;
    }

    private static Kind incomeKind(Received r) {
        return switch (r.chargeType()) {
            case "RENT" -> switch (Objects.toString(r.component(), "")) {
                case "BASE_RENT", "PARKING", "FURNITURE_SURCHARGE", "SUBLETTING_SURCHARGE" -> Kind.RENT;
                case "UTILITY_PREPAYMENT", "HEATING_PREPAYMENT", "UTILITY_FLAT_RATE" -> Kind.PREPAYMENTS;
                default -> Kind.OTHER_INCOME;
            };
            case "STATEMENT_BALANCE" -> Kind.STATEMENT_BALANCES;
            default -> Kind.OTHER_INCOME;
        };
    }

    private static Kind expenseKind(String taxCategory) {
        return switch (taxCategory) {
            case "OPERATING_COSTS" -> Kind.OPERATING_COSTS;
            case "PROPERTY_TAX" -> Kind.PROPERTY_TAX;
            case "MANAGEMENT" -> Kind.MANAGEMENT;
            case "FINANCING_COSTS" -> Kind.FINANCING_COSTS;
            case "INSURANCE" -> Kind.INSURANCE;
            default -> Kind.OTHER;
        };
    }

    /**
     * The owner's part of an amount of the property on a day: by the shares of the whole property valid then; the
     * full amount without owner (the organization) or when the property has no recorded shares.
     */
    static BigDecimal share(BigDecimal amount, List<Share> shares, Long ownerId, LocalDate day) {
        if (ownerId == null || shares.isEmpty()) {
            return amount;
        }
        BigDecimal part = BigDecimal.ZERO;
        for (Share s : shares) {
            boolean valid = (s.validFrom() == null || !s.validFrom().isAfter(day))
                    && (s.validTo() == null || !s.validTo().isBefore(day));
            if (valid && s.ownerContactId() == ownerId) {
                part = part.add(BigDecimal.valueOf(s.numerator()).divide(BigDecimal.valueOf(s.denominator()), 10,
                        RoundingMode.HALF_UP));
            }
        }
        return amount.multiply(part).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional
    void saveDepreciation(long buildingId, Integer version, Depreciation.Data data) {
        repository.propertyOfBuilding(buildingId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (data.landShare().compareTo(data.acquisitionCost()) >= 0) {
            throw new FieldValidationException("landShareAmount", "BelowAcquisitionCost");
        }
        if (!repository.saveDepreciation(buildingId, version, data)) {
            throw new ConcurrentModificationException();
        }
    }
}
