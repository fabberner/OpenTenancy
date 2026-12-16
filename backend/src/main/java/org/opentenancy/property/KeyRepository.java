package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.HANDOVER_PROTOCOL;
import static org.opentenancy.jooq.Tables.KEY_EVENT;
import static org.opentenancy.jooq.Tables.KEY_HANDOVER;
import static org.opentenancy.jooq.Tables.KEY_ITEM;
import static org.opentenancy.jooq.Tables.KEY_LOCK;
import static org.opentenancy.jooq.Tables.KEY_TYPE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.LOCKING_SYSTEM;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** The key register of a property (requirement 176). Requires the tenant to be bound. */
@Repository
class KeyRepository {

    enum KeyKind {
        HOUSE_DOOR,
        APARTMENT,
        MAILBOX,
        CELLAR,
        GARAGE,
        COMMON_ROOM,
        MASTER,
        OTHER
    }

    enum KeyStatus {
        IN_STOCK,
        ISSUED,
        LOST,
        DESTROYED
    }

    enum EventKind {
        ISSUE,
        RETURN,
        LOSS,
        FOUND
    }

    record LockingSystemData(String name, String manufacturer, String systemNumber, String securityCardLocation,
            String note) {
    }

    record LockingSystem(long id, long propertyId, LockingSystemData data, int version) {
    }

    record Lock(String name, Long buildingId, Long unitId) {
    }

    record KeyTypeData(Long lockingSystemId, String name, KeyKind kind, String note, List<Lock> locks) {
    }

    /** The holder of a key: a lease, a contact, a staff user or a free name; at most one. */
    record Holder(Long leaseId, Long contactId, Long userId, String name) {

        static final Holder NONE = new Holder(null, null, null, null);

        @Override
        public String toString() {
            return "Holder[redacted]";
        }
    }

    record KeyItem(long id, long keyTypeId, String number, KeyStatus status, Holder holder, String holderLabel,
            LocalDate issuedOn, int version) {

        @Override
        public String toString() {
            return "KeyItem[id=" + id + ", status=" + status + "]";
        }
    }

    record KeyType(long id, long propertyId, KeyTypeData data, String lockingSystemName, List<KeyItem> keys,
            int version) {
    }

    record Event(long id, long keyItemId, String number, String keyTypeName, EventKind kind, LocalDate date,
            String holderLabel, String note, Long documentId, String createdBy) {

        @Override
        public String toString() {
            return "Event[id=" + id + ", kind=" + kind + ", redacted]";
        }
    }

    /** A key with its type, for the lists of a lease, a contact and the portal. */
    record HeldKey(long id, String number, String keyTypeName, KeyKind kind, String propertyName,
            LocalDate issuedOn) {
    }

    private static final Field<String> HOLDER_LABEL = DSL.coalesce(LEASE.REFERENCE, CONTACT.DISPLAY_NAME,
            APP_USER.DISPLAY_NAME, KEY_ITEM.HOLDER_NAME).as("holder_label");

    private final DSLContext dsl;

    KeyRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    // Locking systems

    List<LockingSystem> systems(long propertyId) {
        return dsl.selectFrom(LOCKING_SYSTEM).where(LOCKING_SYSTEM.PROPERTY_ID.eq(propertyId))
                .orderBy(LOCKING_SYSTEM.NAME, LOCKING_SYSTEM.ID)
                .fetch(r -> new LockingSystem(r.getId(), r.getPropertyId(), new LockingSystemData(r.getName(),
                        r.getManufacturer(), r.getSystemNumber(), r.getSecurityCardLocation(), r.getNote()),
                        r.getVersion()));
    }

    Optional<LockingSystem> system(long id) {
        return dsl.selectFrom(LOCKING_SYSTEM).where(LOCKING_SYSTEM.ID.eq(id))
                .fetchOptional(r -> new LockingSystem(r.getId(), r.getPropertyId(), new LockingSystemData(
                        r.getName(), r.getManufacturer(), r.getSystemNumber(), r.getSecurityCardLocation(),
                        r.getNote()), r.getVersion()));
    }

    long insertSystem(long propertyId, LockingSystemData d) {
        return dsl.insertInto(LOCKING_SYSTEM).set(LOCKING_SYSTEM.PROPERTY_ID, propertyId)
                .set(LOCKING_SYSTEM.NAME, d.name()).set(LOCKING_SYSTEM.MANUFACTURER, d.manufacturer())
                .set(LOCKING_SYSTEM.SYSTEM_NUMBER, d.systemNumber())
                .set(LOCKING_SYSTEM.SECURITY_CARD_LOCATION, d.securityCardLocation())
                .set(LOCKING_SYSTEM.NOTE, d.note()).returning(LOCKING_SYSTEM.ID).fetchSingle(LOCKING_SYSTEM.ID);
    }

    boolean updateSystem(long id, int version, LockingSystemData d) {
        return dsl.update(LOCKING_SYSTEM).set(LOCKING_SYSTEM.NAME, d.name())
                .set(LOCKING_SYSTEM.MANUFACTURER, d.manufacturer()).set(LOCKING_SYSTEM.SYSTEM_NUMBER, d.systemNumber())
                .set(LOCKING_SYSTEM.SECURITY_CARD_LOCATION, d.securityCardLocation())
                .set(LOCKING_SYSTEM.NOTE, d.note())
                .where(LOCKING_SYSTEM.ID.eq(id), LOCKING_SYSTEM.VERSION.eq(version)).execute() == 1;
    }

    boolean deleteSystem(long id, int version) {
        return dsl.deleteFrom(LOCKING_SYSTEM).where(LOCKING_SYSTEM.ID.eq(id), LOCKING_SYSTEM.VERSION.eq(version))
                .execute() == 1;
    }

    // Key types and keys

    List<KeyType> types(long propertyId) {
        return types(KEY_TYPE.PROPERTY_ID.eq(propertyId));
    }

    Optional<KeyType> type(long id) {
        return types(KEY_TYPE.ID.eq(id)).stream().findFirst();
    }

    private List<KeyType> types(Condition condition) {
        List<Record> rows = dsl.select(KEY_TYPE.fields()).select(LOCKING_SYSTEM.NAME).from(KEY_TYPE)
                .leftJoin(LOCKING_SYSTEM).on(LOCKING_SYSTEM.ID.eq(KEY_TYPE.LOCKING_SYSTEM_ID))
                .where(condition).orderBy(KEY_TYPE.NAME, KEY_TYPE.ID).fetch().stream().toList();
        List<Long> ids = rows.stream().map(r -> r.get(KEY_TYPE.ID)).toList();
        Map<Long, List<Lock>> locks = new HashMap<>();
        dsl.selectFrom(KEY_LOCK).where(KEY_LOCK.KEY_TYPE_ID.in(ids)).orderBy(KEY_LOCK.ID)
                .forEach(r -> locks.computeIfAbsent(r.getKeyTypeId(), k -> new ArrayList<>())
                        .add(new Lock(r.getName(), r.getBuildingId(), r.getUnitId())));
        Map<Long, List<KeyItem>> keys = new HashMap<>();
        keys(KEY_ITEM.KEY_TYPE_ID.in(ids)).forEach(k -> keys.computeIfAbsent(k.keyTypeId(), x -> new ArrayList<>())
                .add(k));
        return rows.stream().map(r -> {
            long id = r.get(KEY_TYPE.ID);
            return new KeyType(id, r.get(KEY_TYPE.PROPERTY_ID), new KeyTypeData(r.get(KEY_TYPE.LOCKING_SYSTEM_ID),
                    r.get(KEY_TYPE.NAME), KeyKind.valueOf(r.get(KEY_TYPE.KIND)), r.get(KEY_TYPE.NOTE),
                    locks.getOrDefault(id, List.of())), r.get(LOCKING_SYSTEM.NAME), keys.getOrDefault(id, List.of()),
                    r.get(KEY_TYPE.VERSION));
        }).toList();
    }

    List<KeyItem> keys(Condition condition) {
        return dsl.select(KEY_ITEM.fields()).select(HOLDER_LABEL).from(KEY_ITEM)
                .leftJoin(LEASE).on(LEASE.ID.eq(KEY_ITEM.LEASE_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(KEY_ITEM.CONTACT_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(KEY_ITEM.USER_ID))
                .where(condition).orderBy(KEY_ITEM.KEY_TYPE_ID, DSL.length(KEY_ITEM.NUMBER), KEY_ITEM.NUMBER)
                .fetch(r -> new KeyItem(r.get(KEY_ITEM.ID), r.get(KEY_ITEM.KEY_TYPE_ID), r.get(KEY_ITEM.NUMBER),
                        KeyStatus.valueOf(r.get(KEY_ITEM.STATUS)), new Holder(r.get(KEY_ITEM.LEASE_ID),
                        r.get(KEY_ITEM.CONTACT_ID), r.get(KEY_ITEM.USER_ID), r.get(KEY_ITEM.HOLDER_NAME)),
                        r.get(HOLDER_LABEL), r.get(KEY_ITEM.ISSUED_ON), r.get(KEY_ITEM.VERSION)));
    }

    List<KeyItem> keysByIds(List<Long> ids) {
        return keys(KEY_ITEM.ID.in(ids));
    }

    long insertType(long propertyId, KeyTypeData d) {
        long id = dsl.insertInto(KEY_TYPE).set(KEY_TYPE.PROPERTY_ID, propertyId)
                .set(KEY_TYPE.LOCKING_SYSTEM_ID, d.lockingSystemId()).set(KEY_TYPE.NAME, d.name())
                .set(KEY_TYPE.KIND, d.kind().name()).set(KEY_TYPE.NOTE, d.note())
                .returning(KEY_TYPE.ID).fetchSingle(KEY_TYPE.ID);
        replaceLocks(id, d.locks());
        return id;
    }

    boolean updateType(long id, int version, KeyTypeData d) {
        boolean updated = dsl.update(KEY_TYPE).set(KEY_TYPE.LOCKING_SYSTEM_ID, d.lockingSystemId())
                .set(KEY_TYPE.NAME, d.name()).set(KEY_TYPE.KIND, d.kind().name()).set(KEY_TYPE.NOTE, d.note())
                .where(KEY_TYPE.ID.eq(id), KEY_TYPE.VERSION.eq(version)).execute() == 1;
        if (updated) {
            replaceLocks(id, d.locks());
        }
        return updated;
    }

    private void replaceLocks(long typeId, List<Lock> locks) {
        dsl.deleteFrom(KEY_LOCK).where(KEY_LOCK.KEY_TYPE_ID.eq(typeId)).execute();
        for (Lock lock : locks) {
            dsl.insertInto(KEY_LOCK).set(KEY_LOCK.KEY_TYPE_ID, typeId).set(KEY_LOCK.NAME, lock.name())
                    .set(KEY_LOCK.BUILDING_ID, lock.buildingId()).set(KEY_LOCK.UNIT_ID, lock.unitId()).execute();
        }
    }

    boolean deleteType(long id, int version) {
        return dsl.deleteFrom(KEY_TYPE).where(KEY_TYPE.ID.eq(id), KEY_TYPE.VERSION.eq(version)).execute() == 1;
    }

    boolean numberExists(long typeId, String number) {
        return dsl.fetchExists(KEY_ITEM, KEY_ITEM.KEY_TYPE_ID.eq(typeId), KEY_ITEM.NUMBER.eq(number));
    }

    void insertKey(long typeId, String number) {
        dsl.insertInto(KEY_ITEM).set(KEY_ITEM.KEY_TYPE_ID, typeId).set(KEY_ITEM.NUMBER, number).execute();
    }

    boolean deleteKey(long id, int version) {
        return dsl.deleteFrom(KEY_ITEM).where(KEY_ITEM.ID.eq(id), KEY_ITEM.VERSION.eq(version)).execute() == 1;
    }

    /** Sets status and holder and records the event. */
    void book(KeyItem key, EventKind kind, KeyStatus status, Holder holder, LocalDate date, String note,
            Long documentId, Long protocolId) {
        dsl.update(KEY_ITEM).set(KEY_ITEM.STATUS, status.name()).set(KEY_ITEM.LEASE_ID, holder.leaseId())
                .set(KEY_ITEM.CONTACT_ID, holder.contactId()).set(KEY_ITEM.USER_ID, holder.userId())
                .set(KEY_ITEM.HOLDER_NAME, holder.name())
                .set(KEY_ITEM.ISSUED_ON, status == KeyStatus.ISSUED ? date : null)
                .where(KEY_ITEM.ID.eq(key.id())).execute();
        Holder eventHolder = kind == EventKind.ISSUE ? holder : key.holder();
        dsl.insertInto(KEY_EVENT).set(KEY_EVENT.KEY_ITEM_ID, key.id()).set(KEY_EVENT.KIND, kind.name())
                .set(KEY_EVENT.EVENT_DATE, date).set(KEY_EVENT.LEASE_ID, eventHolder.leaseId())
                .set(KEY_EVENT.CONTACT_ID, eventHolder.contactId()).set(KEY_EVENT.USER_ID, eventHolder.userId())
                .set(KEY_EVENT.HOLDER_NAME, eventHolder.name()).set(KEY_EVENT.NOTE, note)
                .set(KEY_EVENT.DOCUMENT_ID, documentId).set(KEY_EVENT.HANDOVER_PROTOCOL_ID, protocolId).execute();
    }

    void setDocument(List<Long> keyIds, LocalDate date, long documentId) {
        dsl.update(KEY_EVENT).set(KEY_EVENT.DOCUMENT_ID, documentId)
                .where(KEY_EVENT.KEY_ITEM_ID.in(keyIds), KEY_EVENT.EVENT_DATE.eq(date),
                        KEY_EVENT.DOCUMENT_ID.isNull(), KEY_EVENT.KIND.in("ISSUE", "RETURN"))
                .execute();
    }

    List<Event> events(long propertyId) {
        var eventLease = LEASE.as("event_lease");
        var eventContact = CONTACT.as("event_contact");
        var eventUser = APP_USER.as("event_user");
        var author = APP_USER.as("author");
        return dsl.select(KEY_EVENT.ID, KEY_EVENT.KEY_ITEM_ID, KEY_ITEM.NUMBER, KEY_TYPE.NAME, KEY_EVENT.KIND,
                        KEY_EVENT.EVENT_DATE, DSL.coalesce(eventLease.REFERENCE, eventContact.DISPLAY_NAME,
                                eventUser.DISPLAY_NAME, KEY_EVENT.HOLDER_NAME), KEY_EVENT.NOTE, KEY_EVENT.DOCUMENT_ID,
                        author.DISPLAY_NAME)
                .from(KEY_EVENT).join(KEY_ITEM).on(KEY_ITEM.ID.eq(KEY_EVENT.KEY_ITEM_ID))
                .join(KEY_TYPE).on(KEY_TYPE.ID.eq(KEY_ITEM.KEY_TYPE_ID))
                .leftJoin(eventLease).on(eventLease.ID.eq(KEY_EVENT.LEASE_ID))
                .leftJoin(eventContact).on(eventContact.ID.eq(KEY_EVENT.CONTACT_ID))
                .leftJoin(eventUser).on(eventUser.ID.eq(KEY_EVENT.USER_ID))
                .leftJoin(author).on(author.ID.eq(KEY_EVENT.CREATED_BY))
                .where(KEY_TYPE.PROPERTY_ID.eq(propertyId))
                .orderBy(KEY_EVENT.EVENT_DATE.desc(), KEY_EVENT.ID.desc()).limit(200)
                .fetch(r -> new Event(r.value1(), r.value2(), r.value3(), r.value4(), EventKind.valueOf(r.value5()),
                        r.value6(), r.value7(), r.value8(), r.value9(), r.value10()));
    }

    /** The keys a lease, contact or user holds now. */
    List<HeldKey> held(Condition holder) {
        return dsl.select(KEY_ITEM.ID, KEY_ITEM.NUMBER, KEY_TYPE.NAME, KEY_TYPE.KIND, PROPERTY.NAME,
                        KEY_ITEM.ISSUED_ON)
                .from(KEY_ITEM).join(KEY_TYPE).on(KEY_TYPE.ID.eq(KEY_ITEM.KEY_TYPE_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(KEY_TYPE.PROPERTY_ID))
                .where(holder, KEY_ITEM.STATUS.eq(KeyStatus.ISSUED.name()))
                .orderBy(KEY_TYPE.NAME, KEY_ITEM.NUMBER)
                .fetch(r -> new HeldKey(r.value1(), r.value2(), r.value3(), KeyKind.valueOf(r.value4()), r.value5(),
                        r.value6()));
    }

    List<HeldKey> heldByLease(long leaseId) {
        return held(KEY_ITEM.LEASE_ID.eq(leaseId));
    }

    List<HeldKey> heldByContact(long contactId) {
        return held(KEY_ITEM.CONTACT_ID.eq(contactId));
    }

    /** All locks of the types of a locking system (for a lost master key). */
    List<String> locksOfSystem(long lockingSystemId) {
        return dsl.selectDistinct(KEY_LOCK.NAME).from(KEY_LOCK).join(KEY_TYPE).on(KEY_TYPE.ID.eq(KEY_LOCK.KEY_TYPE_ID))
                .where(KEY_TYPE.LOCKING_SYSTEM_ID.eq(lockingSystemId)).orderBy(KEY_LOCK.NAME)
                .fetch(KEY_LOCK.NAME);
    }

    // Checks

    boolean propertyExists(long propertyId) {
        return dsl.fetchExists(PROPERTY, PROPERTY.ID.eq(propertyId));
    }

    boolean buildingOfProperty(long buildingId, long propertyId) {
        return dsl.fetchExists(BUILDING, BUILDING.ID.eq(buildingId), BUILDING.PROPERTY_ID.eq(propertyId));
    }

    boolean unitOfProperty(long unitId, long propertyId) {
        return dsl.fetchExists(dsl.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }

    boolean leaseOfProperty(long leaseId, long propertyId) {
        return dsl.fetchExists(dsl.selectOne().from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    boolean userExists(long userId) {
        return dsl.fetchExists(APP_USER, APP_USER.ID.eq(userId));
    }

    String propertyName(long propertyId) {
        return dsl.select(PROPERTY.NAME).from(PROPERTY).where(PROPERTY.ID.eq(propertyId)).fetchOne(PROPERTY.NAME);
    }

    String organizationName() {
        return dsl.select(ORGANIZATION.NAME).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(DSL.field("current_tenant_id()", Long.class))).fetchOne(ORGANIZATION.NAME);
    }

    /** Lease reference, contact or user name of a holder, for the receipt. */
    String holderLabel(Holder holder) {
        if (holder.leaseId() != null) {
            return dsl.select(LEASE.REFERENCE).from(LEASE).where(LEASE.ID.eq(holder.leaseId()))
                    .fetchOne(LEASE.REFERENCE);
        }
        if (holder.contactId() != null) {
            return dsl.select(CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.ID.eq(holder.contactId()))
                    .fetchOne(CONTACT.DISPLAY_NAME);
        }
        if (holder.userId() != null) {
            return dsl.select(APP_USER.DISPLAY_NAME).from(APP_USER).where(APP_USER.ID.eq(holder.userId()))
                    .fetchOne(APP_USER.DISPLAY_NAME);
        }
        return holder.name();
    }

    // Handover protocols

    /** Lease, property and kind of a handover protocol, and whether it is a draft. */
    record Protocol(long id, long leaseId, long propertyId, boolean moveIn, boolean draft) {
    }

    Optional<Protocol> protocol(long protocolId) {
        return dsl.select(HANDOVER_PROTOCOL.ID, HANDOVER_PROTOCOL.LEASE_ID, BUILDING.PROPERTY_ID,
                        HANDOVER_PROTOCOL.KIND, HANDOVER_PROTOCOL.STATUS)
                .from(HANDOVER_PROTOCOL)
                .join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(HANDOVER_PROTOCOL.LEASE_ID))
                .join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(HANDOVER_PROTOCOL.ID.eq(protocolId)).limit(1)
                .fetchOptional(r -> new Protocol(r.value1(), r.value2(), r.value3(), "MOVE_IN".equals(r.value4()),
                        "DRAFT".equals(r.value5())));
    }

    List<Long> handoverKeys(long protocolId) {
        return dsl.select(KEY_HANDOVER.KEY_ITEM_ID).from(KEY_HANDOVER)
                .where(KEY_HANDOVER.HANDOVER_PROTOCOL_ID.eq(protocolId)).fetch(KEY_HANDOVER.KEY_ITEM_ID);
    }

    void replaceHandoverKeys(long protocolId, List<Long> keyIds) {
        dsl.deleteFrom(KEY_HANDOVER).where(KEY_HANDOVER.HANDOVER_PROTOCOL_ID.eq(protocolId)).execute();
        for (Long keyId : keyIds) {
            dsl.insertInto(KEY_HANDOVER).set(KEY_HANDOVER.HANDOVER_PROTOCOL_ID, protocolId)
                    .set(KEY_HANDOVER.KEY_ITEM_ID, keyId).execute();
        }
    }

    /** Keys of the property in stock, for a move-in. */
    List<KeyItem> inStock(long propertyId) {
        return keys(KEY_ITEM.STATUS.eq(KeyStatus.IN_STOCK.name()).and(KEY_ITEM.KEY_TYPE_ID.in(
                DSL.select(KEY_TYPE.ID).from(KEY_TYPE).where(KEY_TYPE.PROPERTY_ID.eq(propertyId)))));
    }

    /** Keys issued to the lease, for a move-out. */
    List<KeyItem> issuedTo(long leaseId) {
        return keys(KEY_ITEM.STATUS.eq(KeyStatus.ISSUED.name()).and(KEY_ITEM.LEASE_ID.eq(leaseId)));
    }

    /** How many keys are still issued to the lease (requirement 216: the move-out step "Return keys"). */
    int issuedCount(long leaseId) {
        return dsl.fetchCount(KEY_ITEM, KEY_ITEM.STATUS.eq(KeyStatus.ISSUED.name()), KEY_ITEM.LEASE_ID.eq(leaseId));
    }

    /** Names of the key types of the keys, for the choice. */
    Map<Long, String> typeNames(List<Long> typeIds) {
        Map<Long, String> names = new HashMap<>();
        dsl.select(KEY_TYPE.ID, KEY_TYPE.NAME).from(KEY_TYPE).where(KEY_TYPE.ID.in(typeIds))
                .forEach(r -> names.put(r.value1(), r.value2()));
        return names;
    }
}
