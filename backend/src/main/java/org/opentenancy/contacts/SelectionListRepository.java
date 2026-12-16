package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.SELECTION_LIST;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/** Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. */
@Repository
class SelectionListRepository {

    /** The entries an organization stored for a list, with the version for optimistic locking. */
    record Stored(SelectionList list, List<String> entries, int version) {
    }

    private final DSLContext dsl;

    SelectionListRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    Map<SelectionList, Stored> findAll() {
        return dsl.selectFrom(SELECTION_LIST).fetch(r -> new Stored(SelectionList.valueOf(r.getList()),
                        List.of(r.getEntries()), r.getVersion()))
                .stream()
                .collect(Collectors.toMap(Stored::list, Function.identity()));
    }

    Optional<Stored> find(SelectionList list) {
        return Optional.ofNullable(findAll().get(list));
    }

    /** Stores the first version of a list; empty if another user stored it meanwhile. */
    boolean insert(SelectionList list, List<String> entries) {
        return dsl.insertInto(SELECTION_LIST)
                .set(SELECTION_LIST.LIST, list.name())
                .set(SELECTION_LIST.ENTRIES, entries.toArray(String[]::new))
                .onConflictDoNothing()
                .execute() == 1;
    }

    /** Replaces the entries if the version matches. */
    boolean update(SelectionList list, List<String> entries, int version) {
        return dsl.update(SELECTION_LIST)
                .set(SELECTION_LIST.ENTRIES, entries.toArray(String[]::new))
                .where(SELECTION_LIST.LIST.eq(list.name()), SELECTION_LIST.VERSION.eq(version))
                .execute() == 1;
    }
}
