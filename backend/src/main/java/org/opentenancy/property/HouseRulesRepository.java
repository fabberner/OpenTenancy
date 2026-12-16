package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HOUSE_RULES;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Versions of house rules (requirement 079). Requires the tenant to be bound. */
@Repository
class HouseRulesRepository {

    /**
     * A version: its form, the text it was saved with (null for versions saved before requirement 173), the generated
     * document and when it applies.
     */
    record Version(long id, long propertyId, LocalDate validFrom, HouseRulesForm form,
            List<HouseRulesText.Section> content, Long documentId, String fileName, String language) {
    }

    private static final TypeReference<List<HouseRulesText.Section>> SECTIONS = new TypeReference<>() {
    };

    /** The details of the property and the organization the house rules name. */
    record PropertyFacts(String name, String street, String houseNumber, String zipCode, String city,
            String responsibleName, String responsibleEmail, String organization, String organizationEmail,
            boolean archived) {
    }

    private final DSLContext dsl;
    private final ObjectMapper json;

    HouseRulesRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    /** The versions of the property, newest first. */
    List<Version> versions(long propertyId) {
        return dsl.select(HOUSE_RULES.fields()).select(DOCUMENT.FILE_NAME).from(HOUSE_RULES)
                .leftJoin(DOCUMENT).on(DOCUMENT.ID.eq(HOUSE_RULES.DOCUMENT_ID))
                .where(HOUSE_RULES.PROPERTY_ID.eq(propertyId))
                .orderBy(HOUSE_RULES.VALID_FROM.desc(), HOUSE_RULES.ID.desc())
                .fetch(r -> new Version(r.get(HOUSE_RULES.ID), r.get(HOUSE_RULES.PROPERTY_ID),
                        r.get(HOUSE_RULES.VALID_FROM),
                        json.readValue(r.get(HOUSE_RULES.FORM_DATA).data(), HouseRulesForm.class),
                        r.get(HOUSE_RULES.CONTENT) == null ? null
                                : json.readValue(r.get(HOUSE_RULES.CONTENT).data(), SECTIONS),
                        r.get(HOUSE_RULES.DOCUMENT_ID), r.get(DOCUMENT.FILE_NAME), r.get(HOUSE_RULES.LANGUAGE)));
    }

    long insert(long propertyId, LocalDate validFrom, HouseRulesForm form, List<HouseRulesText.Section> content,
            long documentId, String language) {
        return dsl.insertInto(HOUSE_RULES)
                .set(HOUSE_RULES.PROPERTY_ID, propertyId)
                .set(HOUSE_RULES.VALID_FROM, validFrom)
                .set(HOUSE_RULES.FORM_DATA, JSONB.jsonb(json.writeValueAsString(form)))
                .set(HOUSE_RULES.CONTENT, JSONB.jsonb(json.writeValueAsString(content)))
                .set(HOUSE_RULES.DOCUMENT_ID, documentId)
                .set(HOUSE_RULES.LANGUAGE, language)
                .returning(HOUSE_RULES.ID).fetchSingle(HOUSE_RULES.ID);
    }

    void delete(long id) {
        dsl.deleteFrom(HOUSE_RULES).where(HOUSE_RULES.ID.eq(id)).execute();
    }

    Optional<PropertyFacts> facts(long propertyId) {
        return dsl.select(PROPERTY.NAME, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY,
                        APP_USER.DISPLAY_NAME, APP_USER.EMAIL, ORGANIZATION.NAME, ORGANIZATION.REPLY_TO_EMAIL,
                        PROPERTY.ARCHIVED_AT.isNotNull())
                .from(PROPERTY).leftJoin(APP_USER).on(APP_USER.ID.eq(PROPERTY.RESPONSIBLE_USER_ID))
                .crossJoin(ORGANIZATION)
                .where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> new PropertyFacts(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7(), r.value8(), r.value9(), r.value10()));
    }
}
