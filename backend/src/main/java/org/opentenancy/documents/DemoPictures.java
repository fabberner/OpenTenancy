package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HOUSING_ENTITLEMENT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.jooq.impl.DSL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Cover pictures of the demo properties (requirement 105, decision 319), only with the demo data of profile "dev":
 * the documents live in the document storage, which Liquibase changesets cannot fill. A property that has a cover
 * already is left as it is, so the pictures are added once. The photos are CC0 (sources in NOTICE).
 *
 * <p>Requirement 225 (gap L84, decision 651): the tenant of the subsidized "Wohnung 1" of Altbau Gartenstraße gets a
 * valid WBS – a generated one-page PDF with its details – so the demo shows a lease whose WBS check passes next to
 * WE 02 in Lindenhof, which keeps its "no WBS" warning. Added once: skipped when the tenant has a WBS.
 */
@Component
@Profile("dev")
class DemoPictures {

    private static final Logger LOG = LoggerFactory.getLogger(DemoPictures.class);
    static final String ORGANIZATION_NAME = "Demo Property Management A";
    /** Property name → picture in {@code demo/pictures/}. */
    static final Map<String, String> PICTURE_BY_PROPERTY = Map.of(
            "Wohnanlage Lindenhof", "lindenhof.jpg",
            "Altbau Gartenstraße", "gartenstrasse.jpg",
            "Wohnhaus Mariahilf", "mariahilf.jpg",
            "Geschäftshaus am Markt", "markt.jpg",
            "Ahornweg 5", "ahornweg.jpg");

    /** The tenant of "Wohnung 1" of Altbau Gartenstraße (lease since 2024-08-01, four persons, 110.30 m², 4.5 rooms). */
    static final String WBS_HOLDER = "Hoffmann, Tim";

    private final DSLContext dsl;
    private final DocumentService documents;
    private final Clock clock;

    DemoPictures(DSLContext dsl, DocumentService documents, Clock clock) {
        this.dsl = dsl;
        this.documents = documents;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    void addCoverPictures() {
        // Without a tenant the organizations are hidden (row-level security); organization_ids() lists them all.
        List<Long> organizations = dsl.select(DSL.field("organization_ids", Long.class))
                .from(DSL.table("organization_ids()")).fetch(Record1::value1);
        int added = 0;
        for (long organization : organizations) {
            added += TenantContext.callWithTenant(organization, () -> isDemo()
                    ? addToPropertiesWithoutCover() + addHousingEntitlement() : 0);
        }
        if (added > 0) {
            LOG.info("Added {} demo pictures and documents.", added);
        }
    }

    private boolean isDemo() {
        return dsl.fetchExists(ORGANIZATION, ORGANIZATION.NAME.eq(ORGANIZATION_NAME));
    }

    /** Uploads the picture of every demo property without cover and makes it the cover; returns how many. */
    int addToPropertiesWithoutCover() {
        int added = 0;
        for (var entry : PICTURE_BY_PROPERTY.entrySet()) {
            Long propertyId = dsl.select(PROPERTY.ID).from(PROPERTY)
                    .where(PROPERTY.NAME.eq(entry.getKey()), PROPERTY.COVER_DOCUMENT_ID.isNull())
                    .fetchOne(PROPERTY.ID);
            if (propertyId == null) {
                continue;
            }
            ClassPathResource picture = new ClassPathResource("demo/pictures/" + entry.getValue());
            long size;
            try {
                size = picture.contentLength();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            Document document = documents.upload(DocumentTarget.property(propertyId, null),
                    new DocumentService.Upload(entry.getValue(), size, picture),
                    new DocumentMetadata(DocumentCategory.PICTURE, null, null, null, "EXTERIOR", null));
            dsl.update(PROPERTY).set(PROPERTY.COVER_DOCUMENT_ID, document.id()).where(PROPERTY.ID.eq(propertyId))
                    .execute();
            added++;
        }
        return added;
    }

    /**
     * A valid WBS of the tenant of "Wohnung 1" in Altbau Gartenstraße (decision 651), valid until the end of next year
     * and large enough for the apartment and the household of the lease; returns 1 if added, 0 if the tenant is
     * missing or has a WBS already.
     */
    int addHousingEntitlement() {
        Long contactId = dsl.select(CONTACT.ID).from(CONTACT).where(CONTACT.DISPLAY_NAME.eq(WBS_HOLDER))
                .fetchOne(CONTACT.ID);
        if (contactId == null || dsl.fetchExists(HOUSING_ENTITLEMENT, HOUSING_ENTITLEMENT.CONTACT_ID.eq(contactId))) {
            return 0;
        }
        LocalDate issuedOn = LocalDate.of(2024, 6, 3);
        LocalDate validUntil = LocalDate.of(LocalDate.now(clock).getYear() + 1, 12, 31);
        byte[] pdf = housingEntitlementPdf(issuedOn, validUntil);
        Document document = documents.upload(DocumentTarget.contact(contactId),
                new DocumentService.Upload("Wohnberechtigungsschein.pdf", pdf.length, new ByteArrayResource(pdf)),
                new DocumentMetadata(DocumentCategory.HOUSING_ENTITLEMENT, "Wohnberechtigungsschein", null,
                        validUntil));
        dsl.insertInto(HOUSING_ENTITLEMENT)
                .set(HOUSING_ENTITLEMENT.DOCUMENT_ID, document.id())
                .set(HOUSING_ENTITLEMENT.CONTACT_ID, contactId)
                .set(HOUSING_ENTITLEMENT.ISSUING_AUTHORITY, "Bezirksamt Musterstadt, Wohnungsamt")
                .set(HOUSING_ENTITLEMENT.ISSUED_ON, issuedOn)
                .set(HOUSING_ENTITLEMENT.VALID_UNTIL, validUntil)
                .set(HOUSING_ENTITLEMENT.HOUSEHOLD_SIZE, 4)
                .set(HOUSING_ENTITLEMENT.MAX_ROOMS, new BigDecimal("5.0"))
                .set(HOUSING_ENTITLEMENT.MAX_AREA_SQM, new BigDecimal("115.00"))
                .set(HOUSING_ENTITLEMENT.TYPE, "WBS 160")
                .execute();
        return 1;
    }

    /** A one-page demo WBS (fictitious authority and person). */
    static byte[] housingEntitlementPdf(LocalDate issuedOn, LocalDate validUntil) {
        DateTimeFormatter date = DateTimeFormatter.ofPattern("dd.MM.yyyy");
        List<String> lines = List.of(
                "Bezirksamt Musterstadt - Wohnungsamt",
                "",
                "Wohnberechtigungsschein (WBS 160)",
                "nach § 5 Wohnungsbindungsgesetz",
                "",
                "Inhaber: Tim Hoffmann",
                "Haushalt: 4 Personen",
                "Angemessene Wohnungsgröße: bis 5 Räume, bis 115 m²",
                "Ausgestellt am: " + date.format(issuedOn),
                "Gültig bis: " + date.format(validUntil),
                "",
                "Demodaten - kein amtliches Dokument.");
        try (PDDocument pdf = new PDDocument(); var out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            pdf.addPage(page);
            try (PDPageContentStream text = new PDPageContentStream(pdf, page)) {
                text.beginText();
                text.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                text.setLeading(18);
                text.newLineAtOffset(72, 760);
                for (String line : lines) {
                    text.showText(line);
                    text.newLine();
                }
                text.endText();
            }
            pdf.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** How many demo pictures a property has (for the test). */
    int pictures(long propertyId) {
        return dsl.fetchCount(DOCUMENT, DOCUMENT.PROPERTY_ID.eq(propertyId), DOCUMENT.PICTURE_TYPE.eq("EXTERIOR"));
    }
}
