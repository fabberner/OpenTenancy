package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.OWNERSHIP;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Predicate;

import org.opentenancy.accounting.OwnerStatementCalculator.BillFact;
import org.opentenancy.accounting.OwnerStatementCalculator.HouseMoneyFact;
import org.opentenancy.accounting.OwnerStatementCalculator.Input;
import org.opentenancy.accounting.OwnerStatementCalculator.Kind;
import org.opentenancy.accounting.OwnerStatementCalculator.Line;
import org.opentenancy.accounting.OwnerStatementCalculator.OwnerShare;
import org.opentenancy.accounting.OwnerStatementCalculator.OwnershipFact;
import org.opentenancy.accounting.OwnerStatementCalculator.PaymentFact;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Income and expenses of an owner per year and month (requirement 073, decision 233), calculated like the owner
 * statement (requirement 023): cash basis, the owner's share of each item on its date, the management fee with VAT.
 * Corrections, opening balances and payouts are left out; they do not belong to a period's result.
 */
@Component
public class OwnerDevelopment {

    /** One period: the owner's income, expenses by expense group (and house money), fee and result. */
    public record Period(String period, BigDecimal income, Map<String, BigDecimal> expenses,
            BigDecimal managementFee, BigDecimal result, boolean beforeOwnership) {
    }

    public record Result(List<Period> years, List<Period> months) {
    }

    private final OwnerStatementRepository statements;
    private final DSLContext dsl;

    OwnerDevelopment(OwnerStatementRepository statements, DSLContext dsl) {
        this.statements = statements;
        this.dsl = dsl;
    }

    /**
     * The last five years and the last twelve months up to today of the owner's ownerships; {@code unitId} limits
     * them to one unit. Requires the tenant to be bound.
     */
    @Transactional(readOnly = true)
    public Result of(long ownerId, Long unitId, LocalDate today) {
        LocalDate first = LocalDate.of(today.getYear() - 4, 1, 1);
        List<Long> properties = dsl.selectDistinct(OWNERSHIP.PROPERTY_ID).from(OWNERSHIP)
                .where(OWNERSHIP.OWNER_CONTACT_ID.eq(ownerId),
                        unitId == null ? DSL.noCondition() : OWNERSHIP.UNIT_ID.eq(unitId))
                .fetch(Record1::value1);
        Map<Long, String> groups = dsl.select(COST_TYPE.ID, COST_TYPE.EXPENSE_GROUP).from(COST_TYPE)
                .fetchMap(Record2::value1, Record2::value2);
        List<Facts> facts = new ArrayList<>();
        LocalDate earliest = null;
        for (long property : properties) {
            List<OwnershipFact> ownerships = statements.ownerships(property).stream()
                    .filter(o -> unitId == null || Objects.equals(o.unitId(), unitId)).toList();
            for (OwnershipFact o : ownerships) {
                if (o.ownerId() == ownerId) {
                    LocalDate from = o.validFrom() == null ? LocalDate.MIN : o.validFrom();
                    earliest = earliest == null || from.isBefore(earliest) ? from : earliest;
                }
            }
            facts.add(new Facts(ownerships, statements.units(property), statements.payments(property, first, today),
                    statements.bills(property, first, today), statements.fees(property),
                    statements.houseMoney(property, first, today)));
        }
        List<Period> years = new ArrayList<>();
        for (int year = first.getYear(); year <= today.getYear(); year++) {
            LocalDate from = LocalDate.of(year, 1, 1);
            LocalDate to = year == today.getYear() ? today : LocalDate.of(year, 12, 31);
            years.add(period(String.valueOf(year), from, to, ownerId, facts, groups, earliest));
        }
        List<Period> months = new ArrayList<>();
        for (YearMonth month = YearMonth.from(today).minusMonths(11); !month.isAfter(YearMonth.from(today));
                month = month.plusMonths(1)) {
            LocalDate to = month.equals(YearMonth.from(today)) ? today : month.atEndOfMonth();
            months.add(period(month.toString(), month.atDay(1), to, ownerId, facts, groups, earliest));
        }
        return new Result(years, months);
    }

    private record Facts(List<OwnershipFact> ownerships, List<OwnerStatementCalculator.UnitFact> units,
            List<PaymentFact> payments, List<BillFact> bills, List<OwnerStatementCalculator.FeeRule> fees,
            List<HouseMoneyFact> houseMoney) {
    }

    private static Period period(String label, LocalDate from, LocalDate to, long ownerId, List<Facts> facts,
            Map<Long, String> groups, LocalDate earliest) {
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal fee = BigDecimal.ZERO;
        BigDecimal spent = BigDecimal.ZERO;
        Map<String, BigDecimal> expenses = new TreeMap<>();
        for (Facts f : facts) {
            Input input = new Input(from, to, f.ownerships(), f.units(),
                    within(f.payments(), p -> !p.date().isBefore(from) && !p.date().isAfter(to)),
                    within(f.bills(), b -> !b.date().isBefore(from) && !b.date().isAfter(to)), List.of(), f.fees(),
                    Map.of(), List.of(), List.of(), List.of(), List.of(),
                    within(f.houseMoney(), h -> !h.date().isBefore(from) && !h.date().isAfter(to)));
            for (OwnerShare share : OwnerStatementCalculator.calculate(input).shares()) {
                if (share.ownerId() != ownerId) {
                    continue;
                }
                income = income.add(share.income());
                spent = spent.add(share.expenses());
                fee = fee.add(share.managementFee()).add(share.managementFeeVat());
                for (Line line : share.lines()) {
                    if (line.kind() == Kind.EXPENSE) {
                        expenses.merge(line.costTypeId() == null ? "OTHER"
                                : groups.getOrDefault(line.costTypeId(), "OTHER"), line.share(), BigDecimal::add);
                    } else if (line.kind() == Kind.HOUSE_MONEY) {
                        expenses.merge("HOUSE_MONEY", line.share(), BigDecimal::add);
                    }
                }
            }
        }
        return new Period(label, income, Map.copyOf(expenses), fee, income.subtract(spent).subtract(fee),
                earliest == null || to.isBefore(earliest));
    }

    private static <T> List<T> within(List<T> items, Predicate<T> inPeriod) {
        return items.stream().filter(inPeriod).toList();
    }
}
