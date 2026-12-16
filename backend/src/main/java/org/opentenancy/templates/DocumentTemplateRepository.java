package org.opentenancy.templates;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.DOCUMENT_TEMPLATE;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Record1;
import org.springframework.stereotype.Repository;

/** Own copies of document templates of the current organization (requirement 056); RLS limits them to the tenant. */
@Repository
class DocumentTemplateRepository {

    /** An own copy; {@code shippedHash} identifies the shipped version it was based on. */
    record Stored(DocumentType type, String language, String body, String shippedHash, OffsetDateTime updatedAt,
            String updatedBy, int version) {

        @Override
        public String toString() {
            return "Stored[" + type + ", " + language + ", version " + version + "]";
        }
    }

    private final DSLContext dsl;

    DocumentTemplateRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    List<Stored> list() {
        return dsl.select(DOCUMENT_TEMPLATE.TYPE, DOCUMENT_TEMPLATE.LANGUAGE, DOCUMENT_TEMPLATE.BODY,
                        DOCUMENT_TEMPLATE.SHIPPED_HASH, DOCUMENT_TEMPLATE.UPDATED_AT, APP_USER.DISPLAY_NAME,
                        DOCUMENT_TEMPLATE.VERSION)
                .from(DOCUMENT_TEMPLATE).leftJoin(APP_USER).on(APP_USER.ID.eq(DOCUMENT_TEMPLATE.UPDATED_BY))
                .fetch(r -> new Stored(DocumentType.valueOf(r.value1()), r.value2(), r.value3(), r.value4(),
                        r.value5(), r.value6(), r.value7()));
    }

    Optional<Stored> find(DocumentType type, String language) {
        return list().stream().filter(s -> s.type() == type && s.language().equals(language)).findFirst();
    }

    Optional<String> body(DocumentType type, String language) {
        return dsl.select(DOCUMENT_TEMPLATE.BODY).from(DOCUMENT_TEMPLATE)
                .where(DOCUMENT_TEMPLATE.TYPE.eq(type.name()), DOCUMENT_TEMPLATE.LANGUAGE.eq(language))
                .fetchOptional(Record1::value1);
    }

    boolean insert(DocumentType type, String language, String body, String shippedHash) {
        return dsl.insertInto(DOCUMENT_TEMPLATE)
                .set(DOCUMENT_TEMPLATE.TYPE, type.name())
                .set(DOCUMENT_TEMPLATE.LANGUAGE, language)
                .set(DOCUMENT_TEMPLATE.BODY, body)
                .set(DOCUMENT_TEMPLATE.SHIPPED_HASH, shippedHash)
                .onConflictDoNothing()
                .execute() == 1;
    }

    boolean update(DocumentType type, String language, String body, String shippedHash, int version) {
        return dsl.update(DOCUMENT_TEMPLATE)
                .set(DOCUMENT_TEMPLATE.BODY, body)
                .set(DOCUMENT_TEMPLATE.SHIPPED_HASH, shippedHash)
                .where(DOCUMENT_TEMPLATE.TYPE.eq(type.name()), DOCUMENT_TEMPLATE.LANGUAGE.eq(language),
                        DOCUMENT_TEMPLATE.VERSION.eq(version))
                .execute() == 1;
    }

    boolean delete(DocumentType type, String language, int version) {
        return dsl.deleteFrom(DOCUMENT_TEMPLATE)
                .where(DOCUMENT_TEMPLATE.TYPE.eq(type.name()), DOCUMENT_TEMPLATE.LANGUAGE.eq(language),
                        DOCUMENT_TEMPLATE.VERSION.eq(version))
                .execute() == 1;
    }
}
