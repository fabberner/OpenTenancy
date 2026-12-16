package org.opentenancy.templates;

import static org.opentenancy.jooq.Tables.LETTER_LAYOUT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;

import java.util.List;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.LetterLayoutRecord;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.templates.LetterLayout.LogoPosition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** The letter layout of the current organization (requirement 055); row level security limits it to the tenant. */
@Repository
class LetterLayoutRepository {

    /** A stored layout with its version for optimistic locking. */
    record Stored(LetterLayout layout, int version) {
    }

    private static final TypeReference<List<List<String>>> COLUMNS = new TypeReference<>() {
    };

    private final DSLContext dsl;
    private final ObjectMapper json;

    LetterLayoutRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    Optional<Stored> find() {
        return dsl.selectFrom(LETTER_LAYOUT).fetchOptional().map(this::stored);
    }

    /** The first layout of the organization; false if another user stored one meanwhile. */
    boolean insert(LetterLayout layout) {
        return dsl.insertInto(LETTER_LAYOUT)
                .set(values(layout))
                .onConflictDoNothing()
                .execute() == 1;
    }

    boolean update(LetterLayout layout, int version) {
        return dsl.update(LETTER_LAYOUT)
                .set(values(layout))
                .where(LETTER_LAYOUT.VERSION.eq(version))
                .execute() == 1;
    }

    boolean delete(int version) {
        return dsl.deleteFrom(LETTER_LAYOUT).where(LETTER_LAYOUT.VERSION.eq(version)).execute() == 1;
    }

    /** Name of the organization and its sender name for letters (organization settings). */
    Names names() {
        return dsl.select(ORGANIZATION.NAME, ORGANIZATION.SENDER_NAME).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(TenantContext.currentTenant().orElseThrow()))
                .fetchOne(r -> new Names(r.value1(), r.value2() == null || r.value2().isBlank()
                        ? r.value1() : r.value2()));
    }

    record Names(String organization, String sender) {
    }

    private LetterLayoutRecord values(LetterLayout l) {
        LetterLayoutRecord r = new LetterLayoutRecord();
        r.setLogoImageId(l.logoImageId());
        r.setLogoPosition(l.logoPosition().name());
        r.setSenderLine(blankToNull(l.senderLine()));
        r.setFooterColumns(JSONB.jsonb(json.writeValueAsString(l.footerColumns())));
        r.setAccentColor(l.accentColor());
        r.setFoldMarks(l.foldMarks());
        r.setPageNumbers(l.pageNumbers());
        r.setLetterheadHtml(blankToNull(l.letterheadHtml()));
        r.setFollowHeaderHtml(blankToNull(l.followHeaderHtml()));
        r.setFooterHtml(blankToNull(l.footerHtml()));
        r.setCss(blankToNull(l.css()));
        // Only the changed fields are written; the audit trigger sets the audit fields.
        r.touched(LETTER_LAYOUT.ID, false);
        r.touched(LETTER_LAYOUT.TENANT_ID, false);
        r.touched(LETTER_LAYOUT.CREATED_AT, false);
        r.touched(LETTER_LAYOUT.CREATED_BY, false);
        r.touched(LETTER_LAYOUT.UPDATED_AT, false);
        r.touched(LETTER_LAYOUT.UPDATED_BY, false);
        r.touched(LETTER_LAYOUT.VERSION, false);
        return r;
    }

    private Stored stored(LetterLayoutRecord r) {
        return new Stored(new LetterLayout(r.getLogoImageId(), LogoPosition.valueOf(r.getLogoPosition()),
                r.getSenderLine(), json.readValue(r.getFooterColumns().data(), COLUMNS), r.getAccentColor(),
                r.getFoldMarks(), r.getPageNumbers(), r.getLetterheadHtml(), r.getFollowHeaderHtml(),
                r.getFooterHtml(), r.getCss()), r.getVersion());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
