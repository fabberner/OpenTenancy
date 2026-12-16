package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.LETTER_TEMPLATE;

import java.util.List;
import java.util.Optional;

import org.opentenancy.communication.ShippedTemplates.Shipped;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.stereotype.Repository;

/** Letter templates (requirement 019). Requires the tenant to be bound (row-level security). */
@Repository
class LetterTemplateRepository {

    private final DSLContext dsl;

    LetterTemplateRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record LetterTemplate(long id, String code, String name, TemplateCategory category, String subject, String body,
            boolean active, String language, int version) {

        boolean shipped() {
            return code != null;
        }
    }

    record TemplateData(String name, TemplateCategory category, String subject, String body, boolean active,
            String language) {
    }

    /** Shipped templates first, then own ones, each by name. */
    List<LetterTemplate> list() {
        return dsl.selectFrom(LETTER_TEMPLATE)
                .orderBy(LETTER_TEMPLATE.CODE.isNull(), LETTER_TEMPLATE.LANGUAGE, LETTER_TEMPLATE.NAME,
                        LETTER_TEMPLATE.ID)
                .fetch(LetterTemplateRepository::toTemplate);
    }

    Optional<LetterTemplate> find(long id) {
        return dsl.selectFrom(LETTER_TEMPLATE).where(LETTER_TEMPLATE.ID.eq(id))
                .fetchOptional(LetterTemplateRepository::toTemplate);
    }

    /** Creates the shipped templates the organization does not have yet. */
    void insertMissing(List<Shipped> shipped) {
        for (Shipped s : shipped) {
            dsl.insertInto(LETTER_TEMPLATE)
                    .set(LETTER_TEMPLATE.CODE, s.code())
                    .set(LETTER_TEMPLATE.NAME, s.name())
                    .set(LETTER_TEMPLATE.CATEGORY, s.category().name())
                    .set(LETTER_TEMPLATE.SUBJECT, s.subject())
                    .set(LETTER_TEMPLATE.BODY, s.body())
                    .set(LETTER_TEMPLATE.LANGUAGE, s.language())
                    .onConflict(LETTER_TEMPLATE.TENANT_ID, LETTER_TEMPLATE.CODE, LETTER_TEMPLATE.LANGUAGE).doNothing()
                    .execute();
        }
    }

    long insert(TemplateData d) {
        return dsl.insertInto(LETTER_TEMPLATE)
                .set(LETTER_TEMPLATE.NAME, d.name())
                .set(LETTER_TEMPLATE.CATEGORY, d.category().name())
                .set(LETTER_TEMPLATE.SUBJECT, d.subject())
                .set(LETTER_TEMPLATE.BODY, d.body())
                .set(LETTER_TEMPLATE.ACTIVE, d.active())
                .set(LETTER_TEMPLATE.LANGUAGE, d.language())
                .returning(LETTER_TEMPLATE.ID).fetchSingle(LETTER_TEMPLATE.ID);
    }

    /** Shipped templates keep their category. */
    boolean update(long id, int expectedVersion, TemplateData d, boolean keepCategory) {
        var update = dsl.update(LETTER_TEMPLATE)
                .set(LETTER_TEMPLATE.NAME, d.name())
                .set(LETTER_TEMPLATE.SUBJECT, d.subject())
                .set(LETTER_TEMPLATE.BODY, d.body())
                .set(LETTER_TEMPLATE.ACTIVE, d.active());
        if (!keepCategory) {
            update = update.set(LETTER_TEMPLATE.CATEGORY, d.category().name())
                    .set(LETTER_TEMPLATE.LANGUAGE, d.language());
        }
        return update.where(LETTER_TEMPLATE.ID.eq(id), LETTER_TEMPLATE.VERSION.eq(expectedVersion)).execute() == 1;
    }

    /** Switches all language versions of a shipped template on or off (requirement 222, decision 638). */
    int setShippedActive(String code, boolean active) {
        return dsl.update(LETTER_TEMPLATE).set(LETTER_TEMPLATE.ACTIVE, active)
                .where(LETTER_TEMPLATE.CODE.eq(code), LETTER_TEMPLATE.ACTIVE.ne(active)).execute();
    }

    boolean delete(long id, int expectedVersion) {
        return dsl.deleteFrom(LETTER_TEMPLATE)
                .where(LETTER_TEMPLATE.ID.eq(id), LETTER_TEMPLATE.VERSION.eq(expectedVersion)).execute() == 1;
    }

    private static LetterTemplate toTemplate(Record r) {
        return new LetterTemplate(r.get(LETTER_TEMPLATE.ID), r.get(LETTER_TEMPLATE.CODE), r.get(LETTER_TEMPLATE.NAME),
                TemplateCategory.valueOf(r.get(LETTER_TEMPLATE.CATEGORY)), r.get(LETTER_TEMPLATE.SUBJECT),
                r.get(LETTER_TEMPLATE.BODY), r.get(LETTER_TEMPLATE.ACTIVE), r.get(LETTER_TEMPLATE.LANGUAGE),
                r.get(LETTER_TEMPLATE.VERSION));
    }
}
