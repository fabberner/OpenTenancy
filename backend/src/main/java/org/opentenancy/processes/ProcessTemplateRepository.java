package org.opentenancy.processes;

import static org.opentenancy.jooq.Tables.PROCESS_TEMPLATE;

import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;

/** Own copies of shipped process templates and own templates of an organization (requirement 062). */
@Repository
class ProcessTemplateRepository {

    private final DSLContext dsl;

    ProcessTemplateRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A stored template; steps as JSON. */
    record Stored(String code, String objectType, String reference, String name, String description,
            String stepsJson, String shippedHash, String language, int version) {
    }

    List<Stored> all() {
        return dsl.selectFrom(PROCESS_TEMPLATE).orderBy(PROCESS_TEMPLATE.NAME)
                .fetch(r -> new Stored(r.getCode(), r.getObjectType(), r.getReference(), r.getName(),
                        r.getDescription(), r.getSteps().data(), r.getShippedHash(), r.getLanguage(),
                        r.getVersion()));
    }

    Optional<Stored> find(String code) {
        return all().stream().filter(t -> t.code().equals(code)).findFirst();
    }

    void insert(String code, String objectType, String reference, String name, String description, String steps,
            String shippedHash, String language) {
        dsl.insertInto(PROCESS_TEMPLATE)
                .set(PROCESS_TEMPLATE.CODE, code)
                .set(PROCESS_TEMPLATE.OBJECT_TYPE, objectType)
                .set(PROCESS_TEMPLATE.REFERENCE, reference)
                .set(PROCESS_TEMPLATE.NAME, name)
                .set(PROCESS_TEMPLATE.DESCRIPTION, description)
                .set(PROCESS_TEMPLATE.STEPS, JSONB.valueOf(steps))
                .set(PROCESS_TEMPLATE.SHIPPED_HASH, shippedHash)
                .set(PROCESS_TEMPLATE.LANGUAGE, language)
                .execute();
    }

    boolean update(String code, int version, String name, String description, String steps, String language) {
        return dsl.update(PROCESS_TEMPLATE)
                .set(PROCESS_TEMPLATE.NAME, name)
                .set(PROCESS_TEMPLATE.DESCRIPTION, description)
                .set(PROCESS_TEMPLATE.STEPS, JSONB.valueOf(steps))
                .set(PROCESS_TEMPLATE.LANGUAGE, language)
                .where(PROCESS_TEMPLATE.CODE.eq(code), PROCESS_TEMPLATE.VERSION.eq(version))
                .execute() == 1;
    }

    boolean delete(String code) {
        return dsl.deleteFrom(PROCESS_TEMPLATE).where(PROCESS_TEMPLATE.CODE.eq(code)).execute() == 1;
    }
}
