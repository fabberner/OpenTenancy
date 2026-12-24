package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_OCCUPANT;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.LETTER_LAYOUT;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.opentenancy.documents.DocumentArchive;
import org.opentenancy.documents.DocumentCategory;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.process.ProcessSignal;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The landlord confirmation under § 19 BMG (requirement 061, decisions 177, 178): the owners of the dwelling as
 * landlord, represented by the management; the event (move-in or move-out) with its date; the address of the dwelling;
 * the names of the persons obliged to register (tenants and recorded co-residents). Archived with the lease as
 * "confirmation" and shared with the portal; an English confirmation also gets the German version, which the
 * registration office reads.
 */
@Component
public class LandlordConfirmations {

    public static final List<String> EVENTS = List.of("MOVE_IN", "MOVE_OUT");

    private final DSLContext dsl;
    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final DocumentArchive documents;
    private final CorrespondenceLanguages languages;
    private final LetterDataRepository letterData;
    private final MessageSource messages;
    private final ApplicationEventPublisher publisher;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    LandlordConfirmations(DSLContext dsl, DocumentTemplates templates, LetterFrames frames,
            DocumentArchive documents, CorrespondenceLanguages languages, LetterDataRepository letterData,
            MessageSource messages, ApplicationEventPublisher publisher, Jurisdictions jurisdictions, Clock clock) {
        this.dsl = dsl;
        this.templates = templates;
        this.frames = frames;
        this.documents = documents;
        this.languages = languages;
        this.letterData = letterData;
        this.messages = messages;
        this.publisher = publisher;
        this.jurisdictions = jurisdictions;
        this.clock = clock;
    }

    /** The persons who may be named: tenants of the lease and co-residents living there on the day. */
    @Transactional(readOnly = true)
    public List<String> persons(long leaseId, LocalDate date) {
        requireLease(leaseId);
        Set<String> names = new LinkedHashSet<>();
        dsl.select(CONTACT.FIRST_NAME, CONTACT.LAST_NAME, CONTACT.COMPANY_NAME).from(LEASE_PARTY)
                .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT"),
                        LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(date)),
                        LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(date)))
                .orderBy(LEASE_PARTY.ID)
                .forEach(r -> names.add(r.value3() != null ? r.value3()
                        : (r.value1() == null ? "" : r.value1() + " ") + r.value2()));
        dsl.select(LEASE_OCCUPANT.FIRST_NAME, LEASE_OCCUPANT.LAST_NAME).from(LEASE_OCCUPANT)
                .where(LEASE_OCCUPANT.LEASE_ID.eq(leaseId), LEASE_OCCUPANT.MOVED_IN_ON.le(date),
                        LEASE_OCCUPANT.MOVED_OUT_ON.isNull().or(LEASE_OCCUPANT.MOVED_OUT_ON.ge(date)))
                .orderBy(LEASE_OCCUPANT.ID)
                .forEach(r -> names.add(r.value1() + " " + r.value2()));
        return List.copyOf(names);
    }

    /**
     * Creates the confirmation for the persons (who must be tenants or co-residents of the lease); returns the
     * archived document (the confirmation in the lease's language).
     */
    @Transactional
    public long create(long leaseId, String event, LocalDate date, List<String> persons) {
        if (!EVENTS.contains(event)) {
            throw new FieldValidationException("event", "Choice");
        }
        requireGermany(leaseId);
        List<String> known = persons(leaseId, date);
        if (persons.isEmpty() || !known.containsAll(persons)) {
            throw new FieldValidationException("persons", "PersonOfLease");
        }
        Language language = languages.forLease(leaseId);
        long document = archive(leaseId, event, date, persons, language);
        if (language != Language.DE) {
            archive(leaseId, event, date, persons, Language.DE);
        }
        publisher.publishEvent(ProcessSignal.lease("LANDLORD_CONFIRMATION", event, leaseId, "DOCUMENT", document));
        return document;
    }

    /** The confirmation of § 19 BMG exists in Germany only (decision 204). */
    public void requireGermany(long leaseId) {
        jurisdictions.ofLease(leaseId).require(LegalArea.REGISTRATION);
    }

    private long archive(long leaseId, String event, LocalDate date, List<String> persons, Language language) {
        return DocumentLanguage.call(language, () -> {
            Locale locale = language.locale();
            Map<String, Object> data = data(leaseId, event, date, persons, locale);
            byte[] pdf = templates.render(DocumentType.LANDLORD_CONFIRMATION, data, locale,
                    frames.document(List.of(), locale));
            String title = (String) data.get("title");
            String fileName = LetterService.fileName(LocalDate.now(clock), title);
            return documents.storeForLease(leaseId, fileName, pdf, DocumentCategory.CONFIRMATION, title, true);
        });
    }

    private Map<String, Object> data(long leaseId, String event, LocalDate date, List<String> persons,
            Locale locale) {
        var lease = dsl.select(LEASE.PROPERTY_ID, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE,
                        PROPERTY.CITY)
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(LEASE.ID.eq(leaseId)).fetchSingle();
        List<String> dwelling = dsl.select(UNIT.NAME, UNIT.FLOOR).from(LEASE_UNIT)
                .join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId)).orderBy(DSL.lower(UNIT.NAME))
                .fetch(r -> r.value2() == null ? r.value1()
                        : r.value1() + ", " + text("confirmation.floor", locale, r.value2()));
        List<Map<String, Object>> landlords = owners(leaseId, lease.value1(), date);
        if (landlords.isEmpty()) {
            throw new ConflictException(ProblemCodes.NO_OWNER,
                    "No owner recorded – the confirmation needs the landlord's name and address.");
        }
        Map<String, Object> texts = new HashMap<>();
        for (String key : List.of("subtitle", "landlord", "event", "on", "address", "persons", "owner",
                "prohibition", "signature")) {
            texts.put(key, text("confirmation." + key, locale));
        }
        texts.put("confirm", text("confirmation.confirm." + event, locale));
        String sender = letterData.sender().name();
        String senderLine = dsl.select(LETTER_LAYOUT.SENDER_LINE).from(LETTER_LAYOUT).fetchOptional(Record1::value1)
                .orElse(null);
        Map<String, Object> data = new HashMap<>();
        data.put("title", text("confirmation.title", locale));
        data.put("text", texts);
        data.put("landlords", landlords);
        data.put("representative", text("confirmation.representedBy", locale,
                senderLine == null || senderLine.isBlank() ? sender : senderLine));
        data.put("event", text("confirmation.eventName." + event, locale));
        data.put("date", DocumentLanguage.format().longDate(date));
        data.put("address", lease.value2() + " " + lease.value3() + ", " + lease.value4() + " " + lease.value5());
        data.put("dwelling", String.join("; ", dwelling));
        data.put("persons", List.copyOf(persons));
        // The owners are named as landlord, so no separate owner line (decision 178).
        data.put("owners", null);
        data.put("place", lease.value5());
        data.put("today", DocumentLanguage.format().longDate(LocalDate.now(clock)));
        return data;
    }

    /** The owners of the lease's units on the day, else those of the whole property, with their current address. */
    private List<Map<String, Object>> owners(long leaseId, long propertyId, LocalDate date) {
        Condition current = OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(date))
                .and(OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(date)));
        Condition ofUnits = OWNERSHIP.UNIT_ID.in(DSL.select(LEASE_UNIT.UNIT_ID).from(LEASE_UNIT)
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId)));
        List<Map<String, Object>> owners = owners(current.and(ofUnits));
        return owners.isEmpty()
                ? owners(current.and(OWNERSHIP.PROPERTY_ID.eq(propertyId)).and(OWNERSHIP.UNIT_ID.isNull()))
                : owners;
    }

    private List<Map<String, Object>> owners(Condition condition) {
        List<Map<String, Object>> owners = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        dsl.select(CONTACT.ID, CONTACT.FIRST_NAME, CONTACT.LAST_NAME, CONTACT.COMPANY_NAME, CONTACT_ADDRESS.STREET,
                        CONTACT_ADDRESS.HOUSE_NUMBER, CONTACT_ADDRESS.ZIP_CODE, CONTACT_ADDRESS.CITY)
                .from(OWNERSHIP).join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .leftJoin(CONTACT_ADDRESS).on(CONTACT_ADDRESS.CONTACT_ID.eq(CONTACT.ID),
                        CONTACT_ADDRESS.TYPE.eq("CURRENT"))
                .where(condition).orderBy(OWNERSHIP.ID)
                .forEach(r -> {
                    if (seen.add(r.value1())) {
                        Map<String, Object> owner = new HashMap<>();
                        owner.put("name", r.value4() != null ? r.value4()
                                : (r.value2() == null ? "" : r.value2() + " ") + r.value3());
                        owner.put("address", r.value5() == null ? "–"
                                : r.value5() + " " + r.value6() + ", " + r.value7() + " " + r.value8());
                        owners.add(owner);
                    }
                });
        return owners;
    }

    private void requireLease(long leaseId) {
        if (!dsl.fetchExists(LEASE, LEASE.ID.eq(leaseId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private String text(String key, Locale locale, Object... args) {
        return messages.getMessage(key, args, locale);
    }
}
