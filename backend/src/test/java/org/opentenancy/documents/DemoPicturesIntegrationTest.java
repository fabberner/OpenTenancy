package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HOUSING_ENTITLEMENT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.shared.tenant.TenantContext;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The cover pictures of the demo data (requirement 105): added once, only to the demo organization's properties. */
@IntegrationTest
class DemoPicturesIntegrationTest {

    @Autowired
    private TestDatabase database;

    @Autowired
    private DSLContext dsl;

    @Autowired
    private DocumentService documents;

    @Autowired
    private Clock clock;

    @Test
    void addsTheCoverPictureOnceAndOnlyInTheDemoOrganization() {
        long demo = database.createOrganization(DemoPictures.ORGANIZATION_NAME);
        long other = database.createOrganization("Hausverwaltung Andere " + System.nanoTime());
        long lindenhof = property(demo, "Wohnanlage Lindenhof");
        long otherLindenhof = property(other, "Wohnanlage Lindenhof");
        long unknown = property(demo, "Gartenhaus");
        DemoPictures pictures = new DemoPictures(dsl, documents, clock);

        pictures.addCoverPictures();
        pictures.addCoverPictures();

        assertThat(cover(lindenhof)).isNotNull();
        assertThat(TenantContext.callWithTenant(demo, () -> pictures.pictures(lindenhof))).isEqualTo(1);
        assertThat(cover(otherLindenhof)).isNull();
        assertThat(cover(unknown)).isNull();
        // Every picture of the list exists on the classpath.
        DemoPictures.PICTURE_BY_PROPERTY.values().forEach(name ->
                assertThat(getClass().getResource("/demo/pictures/" + name)).as(name).isNotNull());
    }

    @Test
    void addsAValidHousingEntitlementForTheTenantOfTheSubsidizedApartmentOnce() {
        // Requirement 225 (L84, decision 651): the WBS of Tim Hoffmann, large enough for his apartment and household.
        long demo = database.createOrganization(DemoPictures.ORGANIZATION_NAME);
        long tim = database.asOwner().insertInto(CONTACT).set(CONTACT.TENANT_ID, demo).set(CONTACT.KIND, "PERSON")
                .set(CONTACT.FIRST_NAME, "Tim").set(CONTACT.LAST_NAME, "Hoffmann").returning(CONTACT.ID)
                .fetchSingle(CONTACT.ID);
        DemoPictures pictures = new DemoPictures(dsl, documents, clock);

        pictures.addCoverPictures();
        pictures.addCoverPictures();

        var wbs = database.asOwner().selectFrom(HOUSING_ENTITLEMENT).where(HOUSING_ENTITLEMENT.CONTACT_ID.eq(tim))
                .fetch();
        assertThat(wbs).hasSize(1);
        LocalDate endOfNextYear = LocalDate.of(LocalDate.now(clock).getYear() + 1, 12, 31);
        assertThat(wbs.getFirst().getValidUntil()).isEqualTo(endOfNextYear);
        assertThat(wbs.getFirst().getHouseholdSize()).isEqualTo(4);
        assertThat(wbs.getFirst().getMaxAreaSqm()).isEqualByComparingTo(new BigDecimal("115"));
        var document = database.asOwner().select(DOCUMENT.CATEGORY, DOCUMENT.VALID_UNTIL, DOCUMENT.CONTACT_ID)
                .from(DOCUMENT).where(DOCUMENT.ID.eq(wbs.getFirst().getDocumentId())).fetchSingle();
        assertThat(document.value1()).isEqualTo("HOUSING_ENTITLEMENT");
        assertThat(document.value2()).isEqualTo(endOfNextYear);
        assertThat(document.value3()).isEqualTo(tim);
        assertThat(DemoPictures.housingEntitlementPdf(LocalDate.of(2024, 6, 3), endOfNextYear))
                .startsWith("%PDF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }

    private long property(long tenant, String name) {
        return database.asOwner().insertInto(PROPERTY).set(PROPERTY.TENANT_ID, tenant).set(PROPERTY.NAME, name)
                .set(PROPERTY.STREET, "Lindenstraße").set(PROPERTY.HOUSE_NUMBER, "12").set(PROPERTY.ZIP_CODE, "10969")
                .set(PROPERTY.CITY, "Berlin").returning(PROPERTY.ID).fetchSingle(PROPERTY.ID);
    }

    private Long cover(long property) {
        return database.asOwner().select(PROPERTY.COVER_DOCUMENT_ID).from(PROPERTY).where(PROPERTY.ID.eq(property))
                .fetchSingle(PROPERTY.COVER_DOCUMENT_ID);
    }
}
