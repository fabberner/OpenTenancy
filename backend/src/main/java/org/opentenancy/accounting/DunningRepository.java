package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.DUNNING_LEVEL;
import static org.opentenancy.jooq.Tables.DUNNING_NOTICE;
import static org.opentenancy.jooq.Tables.DUNNING_NOTICE_ITEM;
import static org.opentenancy.jooq.Tables.DUNNING_POLICY;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Dunning settings and notices (requirement 009). Requires the tenant to be bound (row-level security). */
@Repository
class DunningRepository {

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "createdAt", DUNNING_NOTICE.CREATED_AT,
            "noticeDate", DUNNING_NOTICE.NOTICE_DATE,
            "totalOverdue", DUNNING_NOTICE.TOTAL_OVERDUE,
            "level", DUNNING_NOTICE.LEVEL), "createdAt", DUNNING_NOTICE.ID);

    private static final char LIKE_ESCAPE = '\\';

    private final DSLContext dsl;

    DunningRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum Status {
        DRAFT,
        APPROVED,
        DISCARDED,
        CANCELLED
    }

    /** A notice of a lease or (ADR-020) a WEG unit account. */
    record Notice(long id, Long leaseId, Long unitAccountId, int level, Status status, LocalDate noticeDate,
            LocalDate deadline, BigDecimal fee, BigDecimal totalOverdue, Long feeChargeId, Long documentId,
            int version) {

        Debtor debtor() {
            return leaseId != null ? Debtor.lease(leaseId) : Debtor.unitAccount(unitAccountId);
        }
    }

    record Item(long chargeId, BigDecimal openAmount) {
    }

    record Level(int level, String name, BigDecimal fee, int deadlineDays) {
    }

    /** Settings of the organization; defaults for whatever is not stored (decision 30). */
    record Settings(BigDecimal minimumAmount, int graceDays, int rentMissingAfterDays, List<Level> levels,
            int version) {

        static final List<Level> DEFAULT_LEVELS = List.of(
                new Level(1, "Zahlungserinnerung", BigDecimal.ZERO.setScale(2), 14),
                new Level(2, "1. Mahnung", BigDecimal.ZERO.setScale(2), 14),
                new Level(3, "Letzte Mahnung", BigDecimal.ZERO.setScale(2), 14));

        Level level(int level) {
            return levels.stream().filter(l -> l.level() == level).findFirst().orElseThrow();
        }

        DunningRules.Policy policy() {
            return new DunningRules.Policy(minimumAmount, graceDays);
        }
    }

    Settings settings() {
        Optional<? extends Record> policy = dsl.selectFrom(DUNNING_POLICY).fetchOptional();
        Map<Integer, Level> stored = new HashMap<>();
        dsl.selectFrom(DUNNING_LEVEL).forEach(r -> stored.put(r.getLevel(),
                new Level(r.getLevel(), r.getName(), r.getFee(), r.getDeadlineDays())));
        List<Level> levels = Settings.DEFAULT_LEVELS.stream().map(l -> stored.getOrDefault(l.level(), l)).toList();
        return policy.map(p -> new Settings(p.get(DUNNING_POLICY.MINIMUM_AMOUNT), p.get(DUNNING_POLICY.GRACE_DAYS),
                        p.get(DUNNING_POLICY.RENT_MISSING_AFTER_DAYS).intValue(), levels, p.get(DUNNING_POLICY.VERSION)))
                .orElse(new Settings(new BigDecimal("10.00"), 5, MissingRent.DEFAULT_DAYS, levels, -1));
    }

    /** Stores the settings; {@code expectedVersion} -1 for the first time. False on a concurrent change. */
    boolean saveSettings(int expectedVersion, BigDecimal minimumAmount, int graceDays, int rentMissingAfterDays,
            List<Level> levels) {
        boolean saved;
        if (expectedVersion < 0) {
            saved = dsl.insertInto(DUNNING_POLICY).set(DUNNING_POLICY.MINIMUM_AMOUNT, minimumAmount)
                    .set(DUNNING_POLICY.GRACE_DAYS, graceDays)
                    .set(DUNNING_POLICY.RENT_MISSING_AFTER_DAYS, (short) rentMissingAfterDays)
                    .onConflictDoNothing().execute() == 1;
        } else {
            saved = dsl.update(DUNNING_POLICY).set(DUNNING_POLICY.MINIMUM_AMOUNT, minimumAmount)
                    .set(DUNNING_POLICY.GRACE_DAYS, graceDays)
                    .set(DUNNING_POLICY.RENT_MISSING_AFTER_DAYS, (short) rentMissingAfterDays)
                    .where(DUNNING_POLICY.VERSION.eq(expectedVersion)).execute() == 1;
        }
        if (!saved) {
            return false;
        }
        for (Level level : levels) {
            dsl.insertInto(DUNNING_LEVEL)
                    .set(DUNNING_LEVEL.LEVEL, level.level())
                    .set(DUNNING_LEVEL.NAME, level.name())
                    .set(DUNNING_LEVEL.FEE, level.fee())
                    .set(DUNNING_LEVEL.DEADLINE_DAYS, level.deadlineDays())
                    .onConflict(DUNNING_LEVEL.TENANT_ID, DUNNING_LEVEL.LEVEL).doUpdate()
                    .set(DUNNING_LEVEL.NAME, level.name())
                    .set(DUNNING_LEVEL.FEE, level.fee())
                    .set(DUNNING_LEVEL.DEADLINE_DAYS, level.deadlineDays())
                    .execute();
        }
        return true;
    }

    PageResponse<Notice> list(Status status, Long leaseId, PageQuery query) {
        return list(new NoticeFilter(status, leaseId, null, null, null, null), query);
    }

    /** Filters of the notice list (requirement 043); all optional. */
    record NoticeFilter(Status status, Long leaseId, Integer level, Long propertyId, LocalDate from, LocalDate to) {
    }

    /**
     * Notices by status, lease, level, property and notice date; the search finds the payment reference of the
     * lease or unit account and the names of the tenants (tables of modules {@code tenancy} and {@code contacts},
     * read-only).
     */
    PageResponse<Notice> list(NoticeFilter filter, PageQuery query) {
        Status status = filter.status();
        Long leaseId = filter.leaseId();
        List<Condition> conditions = new ArrayList<>();
        if (filter.level() != null) {
            conditions.add(DUNNING_NOTICE.LEVEL.eq(filter.level()));
        }
        if (filter.from() != null) {
            conditions.add(DUNNING_NOTICE.NOTICE_DATE.ge(filter.from()));
        }
        if (filter.to() != null) {
            conditions.add(DUNNING_NOTICE.NOTICE_DATE.le(filter.to()));
        }
        if (filter.propertyId() != null) {
            conditions.add(DSL.or(
                    DSL.exists(DSL.selectOne().from(LEASE).where(LEASE.ID.eq(DUNNING_NOTICE.LEASE_ID),
                            LEASE.PROPERTY_ID.eq(filter.propertyId()))),
                    DSL.exists(DSL.selectOne().from(UNIT_ACCOUNT).join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID))
                            .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                            .where(UNIT_ACCOUNT.ID.eq(DUNNING_NOTICE.UNIT_ACCOUNT_ID),
                                    BUILDING.PROPERTY_ID.eq(filter.propertyId())))));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(
                    DSL.exists(DSL.selectOne().from(LEASE).where(LEASE.ID.eq(DUNNING_NOTICE.LEASE_ID),
                            LEASE.REFERENCE.likeIgnoreCase(pattern, LIKE_ESCAPE))),
                    DSL.exists(DSL.selectOne().from(LEASE_PARTY).join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                            .where(LEASE_PARTY.LEASE_ID.eq(DUNNING_NOTICE.LEASE_ID),
                                    CONTACT.DISPLAY_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE))),
                    DSL.exists(DSL.selectOne().from(UNIT_ACCOUNT).where(UNIT_ACCOUNT.ID.eq(DUNNING_NOTICE.UNIT_ACCOUNT_ID),
                            UNIT_ACCOUNT.REFERENCE.likeIgnoreCase(pattern, LIKE_ESCAPE)))));
        }
        if (status != null) {
            conditions.add(DUNNING_NOTICE.STATUS.eq(status.name()));
        }
        if (leaseId != null) {
            conditions.add(DUNNING_NOTICE.LEASE_ID.eq(leaseId));
        }
        Condition where = DSL.and(conditions);
        List<Notice> items = dsl.selectFrom(DUNNING_NOTICE).where(where)
                .orderBy(SORT.orderBy(query.sort())).limit(query.size()).offset(query.offset())
                .fetch(DunningRepository::toNotice);
        return PageResponse.of(items, query, dsl.fetchCount(DUNNING_NOTICE, where));
    }

    /** An approved notice for the layout preview: its reference (lease or unit account), level and date. */
    record ApprovedSample(long id, String reference, int level, LocalDate noticeDate) {
    }

    /** The newest approved notices with a letter (requirement 217, L54); references only, no names. */
    List<ApprovedSample> recentApproved(int limit) {
        return dsl.select(DUNNING_NOTICE.ID, DSL.coalesce(LEASE.REFERENCE, UNIT_ACCOUNT.REFERENCE),
                        DUNNING_NOTICE.LEVEL, DUNNING_NOTICE.NOTICE_DATE)
                .from(DUNNING_NOTICE)
                .leftJoin(LEASE).on(LEASE.ID.eq(DUNNING_NOTICE.LEASE_ID))
                .leftJoin(UNIT_ACCOUNT).on(UNIT_ACCOUNT.ID.eq(DUNNING_NOTICE.UNIT_ACCOUNT_ID))
                .where(DUNNING_NOTICE.STATUS.eq(Status.APPROVED.name()), DUNNING_NOTICE.DOCUMENT_ID.isNotNull())
                .orderBy(DUNNING_NOTICE.NOTICE_DATE.desc(), DUNNING_NOTICE.ID.desc())
                .limit(limit)
                .fetch(r -> new ApprovedSample(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    Optional<Notice> find(long id) {
        return dsl.selectFrom(DUNNING_NOTICE).where(DUNNING_NOTICE.ID.eq(id)).fetchOptional(DunningRepository::toNotice);
    }

    Optional<Notice> draft(Debtor debtor) {
        return dsl.selectFrom(DUNNING_NOTICE)
                .where(debtor.isLease() ? DUNNING_NOTICE.LEASE_ID.eq(debtor.id())
                        : DUNNING_NOTICE.UNIT_ACCOUNT_ID.eq(debtor.id()), DUNNING_NOTICE.STATUS.eq(Status.DRAFT.name()))
                .fetchOptional(DunningRepository::toNotice);
    }

    /** The latest approved notice of each lease and unit account. */
    Map<Debtor, Notice> lastApproved() {
        Map<Debtor, Notice> result = new HashMap<>();
        dsl.selectFrom(DUNNING_NOTICE).where(DUNNING_NOTICE.STATUS.eq(Status.APPROVED.name()))
                .orderBy(DUNNING_NOTICE.NOTICE_DATE, DUNNING_NOTICE.ID)
                .forEach(r -> {
                    Notice notice = toNotice(r);
                    result.put(notice.debtor(), notice);
                });
        return result;
    }

    /** Whether every charge listed in the notice is fully paid by now. */
    boolean settled(long noticeId) {
        return !dsl.fetchExists(DSL.selectOne().from(DUNNING_NOTICE_ITEM)
                .join(CHARGE)
                .on(CHARGE.ID.eq(DUNNING_NOTICE_ITEM.CHARGE_ID))
                .where(DUNNING_NOTICE_ITEM.NOTICE_ID.eq(noticeId),
                        CHARGE.AMOUNT.gt(DSL.field(DSL.select(
                                DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                                .from(PAYMENT_ALLOCATION)
                                .where(PAYMENT_ALLOCATION.CHARGE_ID
                                        .eq(CHARGE.ID))))));
    }

    /** Current unit accounts (ADR-020), for proposing notices. */
    List<Long> unitAccountIds(LocalDate day) {
        return dsl.select(UNIT_ACCOUNT.ID).from(UNIT_ACCOUNT)
                .where(UNIT_ACCOUNT.VALID_TO.isNull().or(UNIT_ACCOUNT.VALID_TO.ge(day.minusYears(3))))
                .orderBy(UNIT_ACCOUNT.ID).fetch(UNIT_ACCOUNT.ID);
    }

    /** Contacts owning the unit of the account in its period. */
    List<Long> ownerContacts(long unitAccountId) {
        var account = dsl.selectFrom(UNIT_ACCOUNT).where(UNIT_ACCOUNT.ID.eq(unitAccountId)).fetchSingle();
        return dsl.selectDistinct(OWNERSHIP.OWNER_CONTACT_ID).from(OWNERSHIP)
                .where(OWNERSHIP.UNIT_ID.eq(account.getUnitId()),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(account.getValidFrom())),
                        account.getValidTo() == null ? DSL.noCondition()
                                : OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(account.getValidTo())))
                .orderBy(OWNERSHIP.OWNER_CONTACT_ID).fetch(OWNERSHIP.OWNER_CONTACT_ID);
    }

    /**
     * The owners of the account's period who receive its letters (requirement 215, L51): the owner marked as
     * recipient of letters for the unit; if the mark changed within the period, the one valid on {@code day}, else
     * the latest. Without a mark every owner of the period (decision 106).
     */
    List<Long> recipientContacts(long unitAccountId, LocalDate day) {
        var account = dsl.selectFrom(UNIT_ACCOUNT).where(UNIT_ACCOUNT.ID.eq(unitAccountId)).fetchSingle();
        var marked = dsl.select(OWNERSHIP.OWNER_CONTACT_ID, OWNERSHIP.VALID_FROM, OWNERSHIP.VALID_TO)
                .from(OWNERSHIP)
                .where(OWNERSHIP.UNIT_ID.eq(account.getUnitId()), OWNERSHIP.LETTER_RECIPIENT.isTrue(),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(account.getValidFrom())),
                        account.getValidTo() == null ? DSL.noCondition()
                                : OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(account.getValidTo())))
                .orderBy(OWNERSHIP.VALID_FROM.desc().nullsLast(), OWNERSHIP.ID.desc()).fetch();
        if (marked.isEmpty()) {
            return ownerContacts(unitAccountId);
        }
        return List.of(marked.stream()
                .filter(r -> (r.value2() == null || !r.value2().isAfter(day))
                        && (r.value3() == null || !r.value3().isBefore(day)))
                .findFirst().orElse(marked.getFirst()).value1());
    }

    /** Reference, names of the letter's recipients, unit and property of a unit account, for the letter. */
    DunningService.Payer unitAccountPayer(long unitAccountId, LocalDate day) {
        var r = dsl.select(UNIT_ACCOUNT.REFERENCE, UNIT.ID, UNIT.NAME, BUILDING.PROPERTY_ID).from(UNIT_ACCOUNT)
                .join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID)).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT_ACCOUNT.ID.eq(unitAccountId)).fetchSingle();
        List<String> names = dsl.select(CONTACT.DISPLAY_NAME).from(CONTACT)
                .where(CONTACT.ID.in(recipientContacts(unitAccountId, day))).orderBy(CONTACT.DISPLAY_NAME)
                .fetch(CONTACT.DISPLAY_NAME);
        return new DunningService.Payer(r.value1(), names, List.of(r.value3()), r.value4(), r.value2());
    }

    /**
     * The postal address of a unit account's letters (decision 613): the current address of the marked recipient,
     * otherwise of the first owner (by name) who has one; empty if no owner has a postal address.
     */
    Optional<List<String>> unitAccountAddress(long unitAccountId, LocalDate day) {
        List<Long> contacts = recipientContacts(unitAccountId, day);
        return dsl.select(CONTACT_ADDRESS.STREET, CONTACT_ADDRESS.HOUSE_NUMBER, CONTACT_ADDRESS.ZIP_CODE,
                        CONTACT_ADDRESS.CITY)
                .from(CONTACT_ADDRESS).join(CONTACT).on(CONTACT.ID.eq(CONTACT_ADDRESS.CONTACT_ID))
                .where(CONTACT_ADDRESS.CONTACT_ID.in(contacts),
                        CONTACT_ADDRESS.TYPE.eq(org.opentenancy.contacts.AddressType.CURRENT.name()))
                .orderBy(CONTACT.DISPLAY_NAME, CONTACT.ID, CONTACT_ADDRESS.VALID_FROM.desc().nullsLast(),
                        CONTACT_ADDRESS.ID.desc())
                .limit(1)
                .fetchOptional(a -> List.of(join(a.value1(), a.value2()), join(a.value3(), a.value4())));
    }

    private static String join(String first, String second) {
        return java.util.stream.Stream.of(first, second).filter(v -> v != null && !v.isBlank())
                .collect(java.util.stream.Collectors.joining(" "));
    }

    List<Item> items(long noticeId) {
        return dsl.select(DUNNING_NOTICE_ITEM.CHARGE_ID, DUNNING_NOTICE_ITEM.OPEN_AMOUNT).from(DUNNING_NOTICE_ITEM)
                .where(DUNNING_NOTICE_ITEM.NOTICE_ID.eq(noticeId)).orderBy(DUNNING_NOTICE_ITEM.ID)
                .fetch(r -> new Item(r.value1(), r.value2()));
    }

    /** The property a debtor belongs to: of the lease, or of the unit of a unit account. */
    Long propertyOf(Debtor debtor) {
        if (debtor.isLease()) {
            return dsl.select(LEASE.PROPERTY_ID).from(LEASE).where(LEASE.ID.eq(debtor.id()))
                    .fetchOne(LEASE.PROPERTY_ID);
        }
        return dsl.select(BUILDING.PROPERTY_ID).from(UNIT_ACCOUNT)
                .join(UNIT).on(UNIT.ID.eq(UNIT_ACCOUNT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT_ACCOUNT.ID.eq(debtor.id()))
                .fetchOne(BUILDING.PROPERTY_ID);
    }

    long insertDraft(Debtor debtor, int level, BigDecimal fee, BigDecimal total, List<Item> items) {
        long id = dsl.insertInto(DUNNING_NOTICE)
                .set(DUNNING_NOTICE.LEASE_ID, debtor.leaseId())
                .set(DUNNING_NOTICE.UNIT_ACCOUNT_ID, debtor.unitAccountId())
                .set(DUNNING_NOTICE.LEVEL, level)
                .set(DUNNING_NOTICE.STATUS, Status.DRAFT.name())
                .set(DUNNING_NOTICE.FEE, fee)
                .set(DUNNING_NOTICE.TOTAL_OVERDUE, total)
                .returning(DUNNING_NOTICE.ID).fetchSingle(DUNNING_NOTICE.ID);
        insertItems(id, items);
        return id;
    }

    /** Updates level, fee, amounts and items of a draft. */
    void updateDraft(long noticeId, int level, BigDecimal fee, BigDecimal total, List<Item> items) {
        dsl.update(DUNNING_NOTICE).set(DUNNING_NOTICE.LEVEL, level).set(DUNNING_NOTICE.FEE, fee)
                .set(DUNNING_NOTICE.TOTAL_OVERDUE, total).where(DUNNING_NOTICE.ID.eq(noticeId)).execute();
        dsl.deleteFrom(DUNNING_NOTICE_ITEM).where(DUNNING_NOTICE_ITEM.NOTICE_ID.eq(noticeId)).execute();
        insertItems(noticeId, items);
    }

    boolean approve(long noticeId, int expectedVersion, LocalDate noticeDate, LocalDate deadline, Long feeChargeId,
            Long documentId) {
        return dsl.update(DUNNING_NOTICE)
                .set(DUNNING_NOTICE.STATUS, Status.APPROVED.name())
                .set(DUNNING_NOTICE.NOTICE_DATE, noticeDate)
                .set(DUNNING_NOTICE.DEADLINE, deadline)
                .set(DUNNING_NOTICE.FEE_CHARGE_ID, feeChargeId)
                .set(DUNNING_NOTICE.DOCUMENT_ID, documentId)
                .where(DUNNING_NOTICE.ID.eq(noticeId), DUNNING_NOTICE.VERSION.eq(expectedVersion),
                        DUNNING_NOTICE.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
    }

    boolean setStatus(long noticeId, Integer expectedVersion, Status from, Status to) {
        Condition version = expectedVersion == null ? DSL.noCondition() : DUNNING_NOTICE.VERSION.eq(expectedVersion);
        return dsl.update(DUNNING_NOTICE).set(DUNNING_NOTICE.STATUS, to.name())
                .where(DUNNING_NOTICE.ID.eq(noticeId), DUNNING_NOTICE.STATUS.eq(from.name()), version)
                .execute() == 1;
    }

    void lock(long noticeId) {
        dsl.select(DUNNING_NOTICE.ID).from(DUNNING_NOTICE).where(DUNNING_NOTICE.ID.eq(noticeId)).forNoKeyUpdate()
                .fetch();
    }

    private void insertItems(long noticeId, List<Item> items) {
        for (Item item : items) {
            dsl.insertInto(DUNNING_NOTICE_ITEM)
                    .set(DUNNING_NOTICE_ITEM.NOTICE_ID, noticeId)
                    .set(DUNNING_NOTICE_ITEM.CHARGE_ID, item.chargeId())
                    .set(DUNNING_NOTICE_ITEM.OPEN_AMOUNT, item.openAmount())
                    .execute();
        }
    }

    private static Notice toNotice(Record r) {
        return new Notice(r.get(DUNNING_NOTICE.ID), r.get(DUNNING_NOTICE.LEASE_ID),
                r.get(DUNNING_NOTICE.UNIT_ACCOUNT_ID), r.get(DUNNING_NOTICE.LEVEL),
                Status.valueOf(r.get(DUNNING_NOTICE.STATUS)), r.get(DUNNING_NOTICE.NOTICE_DATE),
                r.get(DUNNING_NOTICE.DEADLINE), r.get(DUNNING_NOTICE.FEE), r.get(DUNNING_NOTICE.TOTAL_OVERDUE),
                r.get(DUNNING_NOTICE.FEE_CHARGE_ID), r.get(DUNNING_NOTICE.DOCUMENT_ID), r.get(DUNNING_NOTICE.VERSION));
    }
}
