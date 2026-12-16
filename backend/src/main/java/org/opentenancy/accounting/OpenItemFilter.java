package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.DunningService.OpenItem;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.SortField;
import org.jooq.SortOrder;
import org.jooq.impl.DSL;

/**
 * Filters, order and totals per property of the open items (requirement 009, requirement 214 L8). The open items are
 * computed in memory, so these are pure functions over that list.
 *
 * @param propertyId only leases of this property
 * @param level      only leases whose last notice has this level; 0 for leases without a notice
 * @param ageBand    only leases whose oldest missing charge falls into this band
 */
record OpenItemFilter(Long propertyId, Integer level, MissingRent.AgeBand ageBand) {

    static final OpenItemFilter ALL = new OpenItemFilter(null, null, null);

    static final String TOTAL_OVERDUE = "totalOverdue";
    static final String DAYS_OVERDUE = "daysOverdue";

    /** The sortable fields; checked like the other lists (unknown values → 400 INVALID_SORT). */
    private static final SortOptions SORT = SortOptions.of(Map.of(
            TOTAL_OVERDUE, DSL.field(DSL.name(TOTAL_OVERDUE)),
            DAYS_OVERDUE, DSL.field(DSL.name(DAYS_OVERDUE))), TOTAL_OVERDUE, DSL.field(DSL.name("leaseId")));

    boolean matches(OpenItem item) {
        return (propertyId == null || item.lease().propertyId() == propertyId)
                && (level == null || item.lastLevel() == level)
                && (ageBand == null || item.ageBand() == ageBand);
    }

    List<OpenItem> apply(List<OpenItem> items) {
        return items.stream().filter(this::matches).toList();
    }

    /**
     * The items in the order of the {@code sort} parameter: {@code totalOverdue} or {@code daysOverdue}, optionally
     * with {@code ,desc}; without it the highest amount first. Ties are ordered by lease ID.
     */
    static List<OpenItem> sorted(List<OpenItem> items, String sort) {
        Comparator<OpenItem> order;
        if (sort == null || sort.isBlank()) {
            order = Comparator.comparing(OpenItem::totalOverdue).reversed();
        } else {
            SortField<?> field = SORT.orderBy(sort).getFirst();
            order = DAYS_OVERDUE.equals(field.getName()) ? Comparator.comparingLong(OpenItem::daysOverdue)
                    : Comparator.comparing(OpenItem::totalOverdue);
            if (field.getOrder() == SortOrder.DESC) {
                order = order.reversed();
            }
        }
        return items.stream().sorted(order.thenComparingLong(item -> item.lease().leaseId())).toList();
    }

    /** The missing amount of one property: its leases in arrears and their sum. */
    record PropertyTotal(long propertyId, String propertyName, int leases, BigDecimal totalOverdue) {
    }

    /** The totals per property, sorted by property name, and the sum of all. */
    record Totals(List<PropertyTotal> properties, int leases, BigDecimal totalOverdue) {
    }

    static Totals totals(List<OpenItem> items) {
        Map<Long, PropertyTotal> byProperty = new LinkedHashMap<>();
        BigDecimal total = BigDecimal.ZERO;
        for (OpenItem item : items) {
            long id = item.lease().propertyId();
            PropertyTotal before = byProperty.get(id);
            byProperty.put(id, before == null
                    ? new PropertyTotal(id, item.lease().propertyName(), 1, item.totalOverdue())
                    : new PropertyTotal(id, before.propertyName(), before.leases() + 1,
                            before.totalOverdue().add(item.totalOverdue())));
            total = total.add(item.totalOverdue());
        }
        List<PropertyTotal> properties = new ArrayList<>(byProperty.values());
        properties.sort(Comparator.comparing(PropertyTotal::propertyName, String.CASE_INSENSITIVE_ORDER)
                .thenComparingLong(PropertyTotal::propertyId));
        return new Totals(List.copyOf(properties), items.size(), total);
    }
}
