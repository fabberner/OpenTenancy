package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.CHECKLIST_TEMPLATE;

import java.util.List;
import java.util.Optional;

import org.opentenancy.tickets.ShippedChecklists.Section;
import org.opentenancy.tickets.ShippedChecklists.Shipped;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Checklist templates of site inspections (requirement 179). Requires the tenant to be bound. */
@Repository
class ChecklistTemplateRepository {

    private static final TypeReference<List<Section>> SECTIONS = new TypeReference<>() {
    };

    private final DSLContext dsl;
    private final ObjectMapper json;

    ChecklistTemplateRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    record ChecklistTemplate(long id, String name, String language, String shippedKey, List<Section> sections,
            int version) {

        int points() {
            return sections.stream().mapToInt(s -> s.points().size()).sum();
        }
    }

    /** Shipped templates first, then own ones, each by language and name. */
    List<ChecklistTemplate> list() {
        return dsl.selectFrom(CHECKLIST_TEMPLATE)
                .orderBy(CHECKLIST_TEMPLATE.SHIPPED_KEY.isNull(), CHECKLIST_TEMPLATE.LANGUAGE,
                        CHECKLIST_TEMPLATE.NAME, CHECKLIST_TEMPLATE.ID)
                .fetch(this::toTemplate);
    }

    Optional<ChecklistTemplate> find(long id) {
        return dsl.selectFrom(CHECKLIST_TEMPLATE).where(CHECKLIST_TEMPLATE.ID.eq(id)).fetchOptional(this::toTemplate);
    }

    /** Creates the shipped templates the organization does not have yet. */
    void insertMissing(List<Shipped> shipped) {
        for (Shipped s : shipped) {
            dsl.insertInto(CHECKLIST_TEMPLATE)
                    .set(CHECKLIST_TEMPLATE.NAME, s.name())
                    .set(CHECKLIST_TEMPLATE.LANGUAGE, s.language())
                    .set(CHECKLIST_TEMPLATE.SHIPPED_KEY, s.key())
                    .set(CHECKLIST_TEMPLATE.SECTIONS, jsonb(s.sections()))
                    .onConflict(CHECKLIST_TEMPLATE.TENANT_ID, CHECKLIST_TEMPLATE.SHIPPED_KEY,
                            CHECKLIST_TEMPLATE.LANGUAGE).doNothing()
                    .execute();
        }
    }

    long insert(String name, String language, List<Section> sections) {
        return dsl.insertInto(CHECKLIST_TEMPLATE)
                .set(CHECKLIST_TEMPLATE.NAME, name)
                .set(CHECKLIST_TEMPLATE.LANGUAGE, language)
                .set(CHECKLIST_TEMPLATE.SECTIONS, jsonb(sections))
                .returning(CHECKLIST_TEMPLATE.ID).fetchOne(CHECKLIST_TEMPLATE.ID);
    }

    boolean update(long id, int version, String name, List<Section> sections) {
        return dsl.update(CHECKLIST_TEMPLATE)
                .set(CHECKLIST_TEMPLATE.NAME, name)
                .set(CHECKLIST_TEMPLATE.SECTIONS, jsonb(sections))
                .where(CHECKLIST_TEMPLATE.ID.eq(id), CHECKLIST_TEMPLATE.VERSION.eq(version))
                .execute() == 1;
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(CHECKLIST_TEMPLATE)
                .where(CHECKLIST_TEMPLATE.ID.eq(id), CHECKLIST_TEMPLATE.VERSION.eq(version))
                .execute() == 1;
    }

    private JSONB jsonb(List<Section> sections) {
        return JSONB.jsonb(json.writeValueAsString(sections));
    }

    private ChecklistTemplate toTemplate(Record r) {
        return new ChecklistTemplate(r.get(CHECKLIST_TEMPLATE.ID), r.get(CHECKLIST_TEMPLATE.NAME),
                r.get(CHECKLIST_TEMPLATE.LANGUAGE), r.get(CHECKLIST_TEMPLATE.SHIPPED_KEY),
                json.readValue(r.get(CHECKLIST_TEMPLATE.SECTIONS).data(), SECTIONS),
                r.get(CHECKLIST_TEMPLATE.VERSION));
    }
}
