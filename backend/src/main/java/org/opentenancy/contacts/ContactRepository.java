package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.CONTACT_NOTE;
import static org.opentenancy.jooq.Tables.CONTACT_NOTE_LINK;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.opentenancy.jooq.Tables.CONTACT_EXPORT;
import static org.opentenancy.jooq.Tables.SERVICE_CONTRACT;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.ContactRecord;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.shared.text.Strings;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. */
@Repository
class ContactRepository {

    private static final char LIKE_ESCAPE = '\\';

    private static final Field<String> CITY = DSL.field(
            DSL.select(CONTACT_ADDRESS.CITY).from(CONTACT_ADDRESS)
                    .where(CONTACT_ADDRESS.CONTACT_ID.eq(CONTACT.ID), CONTACT_ADDRESS.TYPE.eq(AddressType.CURRENT.name())));

    private static final Field<String> CURRENT_CITY = CITY.as("current_city");

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "name", DSL.lower(CONTACT.DISPLAY_NAME),
            "email", DSL.lower(CONTACT.EMAIL),
            "city", DSL.lower(CITY),
            "id", CONTACT.ID), "name", CONTACT.ID);

    private static final String PINNED_NOTE = "pinned_note";
    /** Length of the pinned note in the list tooltip, subject included (requirement 221). */
    private static final int PINNED_NOTE_LENGTH = 150;

    private final DSLContext dsl;

    ContactRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** List without sensitive fields; searches in name, email and city of the current address. */
    PageResponse<ContactSummary> list(PageQuery query) {
        return list(query, null);
    }

    /** As {@link #list(PageQuery)}, only persons or only companies if {@code kind} is given. */
    PageResponse<ContactSummary> list(PageQuery query, ContactKind kind) {
        return list(new Filter(kind, List.of(), BusinessDays.today()), query);
    }

    /**
     * Filters of the contact list (requirement 045): kind and types (any of them), evaluated on {@code today}.
     * {@code withPinnedNote}: the rows carry the first pinned note (requirement 221; only with access to personal
     * data, decision 636).
     */
    record Filter(ContactKind kind, List<ContactType> types, String trade, LocalDate today, boolean withPinnedNote) {

        Filter {
            types = types == null ? List.of() : List.copyOf(types);
            trade = trade == null || trade.isBlank() ? null : trade.strip();
        }

        Filter(ContactKind kind, List<ContactType> types, String trade, LocalDate today) {
            this(kind, types, trade, today, false);
        }

        Filter(ContactKind kind, List<ContactType> types, LocalDate today) {
            this(kind, types, null, today);
        }
    }

    /** The contacts matching search, kind and types, each with its types. */
    PageResponse<ContactSummary> list(Filter filter, PageQuery query) {
        ContactKind kind = filter.kind();
        String pattern = query.containsPattern();
        Condition search = pattern == null ? DSL.noCondition() : DSL.or(
                CONTACT.DISPLAY_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE),
                CONTACT.EMAIL.likeIgnoreCase(pattern, LIKE_ESCAPE),
                DSL.exists(DSL.selectOne().from(CONTACT_ADDRESS).where(
                        CONTACT_ADDRESS.CONTACT_ID.eq(CONTACT.ID),
                        CONTACT_ADDRESS.TYPE.eq(AddressType.CURRENT.name()),
                        CONTACT_ADDRESS.CITY.likeIgnoreCase(pattern, LIKE_ESCAPE))));
        Condition where = kind == null ? search : search.and(CONTACT.KIND.eq(kind.name()));
        if (!filter.types().isEmpty()) {
            where = where.and(DSL.or(filter.types().stream()
                    .map(type -> ContactTypeConditions.of(type, filter.today())).toList()));
        }
        if (filter.trade() != null) {
            // Requirement 174: service providers of a trade.
            where = where.and(DSL.condition("{0} = any({1})", DSL.val(filter.trade()), CONTACT.TRADES));
        }
        List<Field<Boolean>> typeFields = Arrays.stream(ContactType.values())
                .map(type -> DSL.field(ContactTypeConditions.of(type, filter.today())).as("is_" + type.name()))
                .toList();

        // Requirement 125: the number of pinned notes, for an icon in the list.
        Field<Integer> pinnedNotes = DSL.field(DSL.selectCount().from(CONTACT_NOTE_LINK)
                .where(CONTACT_NOTE_LINK.CONTACT_ID.eq(CONTACT.ID), CONTACT_NOTE_LINK.PINNED_AT.isNotNull()))
                .as("pinned_notes");
        Field<String> pinnedNote = filter.withPinnedNote() ? pinnedNote(CONTACT_NOTE_LINK.CONTACT_ID.eq(CONTACT.ID))
                : DSL.inline((String) null).as(PINNED_NOTE);
        List<ContactSummary> items = dsl.select(CONTACT.ID, CONTACT.KIND, CONTACT.DISPLAY_NAME, CONTACT.EMAIL,
                        DSL.coalesce(CONTACT.PHONE_MOBILE, CONTACT.PHONE_LANDLINE), CURRENT_CITY)
                .select(typeFields).select(pinnedNotes, pinnedNote).select(CONTACT.TRADES)
                .from(CONTACT)
                .where(where)
                .orderBy(SORT.orderBy(query.sort()))
                .limit(query.size())
                .offset(query.offset())
                .fetch(r -> new ContactSummary(r.get(CONTACT.ID), ContactKind.valueOf(r.get(CONTACT.KIND)),
                        r.get(CONTACT.DISPLAY_NAME), r.get(CONTACT.EMAIL), r.get(4, String.class),
                        r.get(CURRENT_CITY), Arrays.stream(ContactType.values())
                                .filter(type -> Boolean.TRUE.equals(r.get("is_" + type.name(), Boolean.class)))
                                .toList(), r.get("pinned_notes", Integer.class),
                        r.get(CONTACT.TRADES) == null ? List.of() : List.of(r.get(CONTACT.TRADES)),
                        Strings.shorten(r.get(pinnedNote), PINNED_NOTE_LENGTH)));
        return PageResponse.of(items, query, dsl.fetchCount(CONTACT, where));
    }

    /**
     * Requirement 221: subject and start of the text of the note pinned last at the object – the note the notes
     * card shows first. Personal data: selected only for users with access to it (decision 636).
     */
    private static Field<String> pinnedNote(Condition link) {
        Field<String> text = DSL.field("concat_ws(' – ', {0}, nullif(btrim(substring({1} from 1 for {2})), ''))",
                String.class, CONTACT_NOTE.SUBJECT, CONTACT_NOTE.BODY, DSL.inline(PINNED_NOTE_LENGTH));
        return DSL.field(DSL.select(text)
                        .from(CONTACT_NOTE_LINK)
                        .join(CONTACT_NOTE).on(CONTACT_NOTE.ID.eq(CONTACT_NOTE_LINK.NOTE_ID))
                        .where(link, CONTACT_NOTE_LINK.PINNED_AT.isNotNull())
                        .orderBy(CONTACT_NOTE_LINK.PINNED_AT.desc(), CONTACT_NOTE.ID.desc())
                        .limit(1))
                .as(PINNED_NOTE);
    }

    /** Whether the contact is the service provider of a service contract (requirement 174). */
    boolean hasServiceContracts(long contactId) {
        return dsl.fetchExists(SERVICE_CONTRACT, SERVICE_CONTRACT.CONTACT_ID.eq(contactId));
    }

    /** What the duplicate check of the import compares (decision 134); no sensitive field except the birth date. */
    record DuplicateKey(long id, String displayName, String email, String firstName, String lastName,
            LocalDate dateOfBirth, String companyName) {

        @Override
        public String toString() {
            return "DuplicateKey[id=" + id + ", redacted]";
        }
    }

    List<DuplicateKey> duplicateKeys() {
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME, CONTACT.EMAIL, CONTACT.FIRST_NAME, CONTACT.LAST_NAME,
                        CONTACT.DATE_OF_BIRTH, CONTACT.COMPANY_NAME)
                .from(CONTACT)
                .fetch(r -> new DuplicateKey(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7()));
    }

    /** A contact of the export with its current address (requirement 045). */
    record ExportRow(Contact contact, Address currentAddress) {

        @Override
        public String toString() {
            return "ExportRow[id=" + contact.id() + ", redacted]";
        }
    }

    /** All contacts matching the filters of the list, sorted like the list; at most {@code limit}. */
    List<ExportRow> export(Filter filter, PageQuery query, int limit) {
        String pattern = query.containsPattern();
        Condition where = pattern == null ? DSL.noCondition() : DSL.or(
                CONTACT.DISPLAY_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE),
                CONTACT.EMAIL.likeIgnoreCase(pattern, LIKE_ESCAPE),
                DSL.exists(DSL.selectOne().from(CONTACT_ADDRESS).where(
                        CONTACT_ADDRESS.CONTACT_ID.eq(CONTACT.ID),
                        CONTACT_ADDRESS.TYPE.eq(AddressType.CURRENT.name()),
                        CONTACT_ADDRESS.CITY.likeIgnoreCase(pattern, LIKE_ESCAPE))));
        if (filter.kind() != null) {
            where = where.and(CONTACT.KIND.eq(filter.kind().name()));
        }
        if (!filter.types().isEmpty()) {
            where = where.and(DSL.or(filter.types().stream()
                    .map(type -> ContactTypeConditions.of(type, filter.today())).toList()));
        }
        if (filter.trade() != null) {
            // Requirement 174: service providers of a trade.
            where = where.and(DSL.condition("{0} = any({1})", DSL.val(filter.trade()), CONTACT.TRADES));
        }
        return dsl.select(CONTACT.fields())
                .select(CONTACT_ADDRESS.STREET, CONTACT_ADDRESS.HOUSE_NUMBER, CONTACT_ADDRESS.ADDRESS_SUPPLEMENT,
                        CONTACT_ADDRESS.ZIP_CODE, CONTACT_ADDRESS.CITY, CONTACT_ADDRESS.COUNTRY_CODE)
                .from(CONTACT)
                .leftJoin(CONTACT_ADDRESS).on(CONTACT_ADDRESS.CONTACT_ID.eq(CONTACT.ID),
                        CONTACT_ADDRESS.TYPE.eq(AddressType.CURRENT.name()))
                .where(where)
                .orderBy(SORT.orderBy(query.sort()))
                .limit(limit)
                .fetch(r -> new ExportRow(toContact(r.into(CONTACT)), r.get(CONTACT_ADDRESS.STREET) == null ? null
                        : new Address(r.get(CONTACT_ADDRESS.STREET), r.get(CONTACT_ADDRESS.HOUSE_NUMBER),
                                r.get(CONTACT_ADDRESS.ADDRESS_SUPPLEMENT), r.get(CONTACT_ADDRESS.ZIP_CODE),
                                r.get(CONTACT_ADDRESS.CITY), r.get(CONTACT_ADDRESS.COUNTRY_CODE))));
    }

    /** Records an export of contacts, so that it appears in the audit log (decision 135). */
    void recordExport(String format, int contactCount, boolean sensitive) {
        dsl.insertInto(CONTACT_EXPORT).set(CONTACT_EXPORT.FORMAT, format)
                .set(CONTACT_EXPORT.CONTACT_COUNT, contactCount).set(CONTACT_EXPORT.SENSITIVE, sensitive).execute();
    }

    Optional<Contact> find(long id) {
        return dsl.selectFrom(CONTACT).where(CONTACT.ID.eq(id)).fetchOptional(ContactRepository::toContact);
    }

    long insert(ContactData data) {
        return dsl.insertInto(CONTACT).set(values(data)).returning(CONTACT.ID).fetchSingle(CONTACT.ID);
    }

    /** False if the contact does not exist or has a different version. */
    boolean update(long id, int expectedVersion, ContactData data) {
        return dsl.update(CONTACT).set(values(data))
                .where(CONTACT.ID.eq(id), CONTACT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** Deletes the contact with its addresses and bank accounts. */
    boolean delete(long id, int expectedVersion) {
        return dsl.deleteFrom(CONTACT).where(CONTACT.ID.eq(id), CONTACT.VERSION.eq(expectedVersion)).execute() == 1;
    }

    /** All changeable columns, including nulls (a record would skip values equal to its initial null). */
    private static Map<Field<?>, Object> values(ContactData d) {
        PersonalDetails personal = d.personalDetails();
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(CONTACT.KIND, d.kind().name());
        values.put(CONTACT.SALUTATION, d.salutation() == null ? null : d.salutation().name());
        values.put(CONTACT.ACADEMIC_TITLE, d.academicTitle());
        values.put(CONTACT.FIRST_NAME, d.firstName());
        values.put(CONTACT.LAST_NAME, d.lastName());
        values.put(CONTACT.COMPANY_NAME, d.companyName());
        values.put(CONTACT.EMAIL, d.email());
        values.put(CONTACT.PHONE_LANDLINE, d.phoneLandline());
        values.put(CONTACT.PHONE_MOBILE, d.phoneMobile());
        values.put(CONTACT.DATE_OF_BIRTH, personal.dateOfBirth());
        values.put(CONTACT.PLACE_OF_BIRTH, personal.placeOfBirth());
        values.put(CONTACT.NATIONALITY, personal.nationality());
        values.put(CONTACT.ID_CARD_NUMBER, personal.idCardNumber());
        values.put(CONTACT.DESCRIPTION, d.description());
        values.put(CONTACT.SERVICE_PROVIDER, d.serviceProvider());
        values.put(CONTACT.TRADES, d.trades().toArray(String[]::new));
        values.put(CONTACT.EMERGENCY_PHONE, d.emergencyPhone());
        values.put(CONTACT.CORRESPONDENCE_LANGUAGE, d.correspondenceLanguage());
        values.put(CONTACT.VAT_ID, d.vatId());
        return values;
    }

    private static Contact toContact(ContactRecord r) {
        PersonalDetails personal = new PersonalDetails(r.getDateOfBirth(), r.getPlaceOfBirth(), r.getNationality(),
                r.getIdCardNumber());
        ContactData data = new ContactData(ContactKind.valueOf(r.getKind()),
                r.getSalutation() == null ? null : Salutation.valueOf(r.getSalutation()), r.getAcademicTitle(),
                r.getFirstName(), r.getLastName(), r.getCompanyName(), r.getEmail(), r.getPhoneLandline(),
                r.getPhoneMobile(), personal, r.getDescription(), r.getServiceProvider(),
                r.getTrades() == null ? List.of() : List.of(r.getTrades()), r.getEmergencyPhone(),
                r.getCorrespondenceLanguage(), r.getVatId());
        return new Contact(r.getId(), data, r.getDisplayName(), r.getVersion());
    }
}
