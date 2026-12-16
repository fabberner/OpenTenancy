package org.opentenancy.portal;

import static org.opentenancy.portal.PortalFixture.body;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * A portal user never sees data of another contact, in the same organization or another one (ADR-019). Every portal
 * endpoint is listed in {@link #COVERED}; {@code PortalScopeCoverageTest} fails when an endpoint is added without
 * being covered here.
 */
@IntegrationTest
class PortalIsolationIntegrationTest {

    /** The portal endpoints whose isolation the tests of this class check. */
    static final Set<String> COVERED = Set.of(
            "GET /api/v1/portal/me",
            "GET /api/v1/portal/leases",
            "GET /api/v1/portal/leases/{id}/account",
            "GET /api/v1/portal/leases/{id}/missing-rent",
            "GET /api/v1/portal/leases/{leaseId}/keys",
            "GET /api/v1/portal/appointment-offers",
            "POST /api/v1/portal/appointment-offers/{offerId}/slots/{slotId}/booking",
            "GET /api/v1/portal/appointments",
            "POST /api/v1/portal/appointments/{id}/cancellation",
            // Requirement 178: isolation checked by PortalCircularIntegrationTest.
            "GET /api/v1/portal/circulars",
            "POST /api/v1/portal/circulars/{id}/read",
            "GET /api/v1/portal/documents",
            "GET /api/v1/portal/documents/{id}/content",
            "GET /api/v1/portal/tickets",
            "GET /api/v1/portal/tickets/{id}",
            "POST /api/v1/portal/tickets",
            "POST /api/v1/portal/tickets/{id}/photos",
            "POST /api/v1/portal/tickets/{id}/comments",
            "GET /api/v1/portal/profile",
            "PUT /api/v1/portal/profile",
            "POST /api/v1/portal/profile/requests",
            // Owner portal (requirement 032): isolation checked by OwnerPortalIntegrationTest.
            "GET /api/v1/portal/properties",
            "GET /api/v1/portal/owner-statements",
            "GET /api/v1/portal/owner-statements/{shareId}/letter",
            // Development (requirement 073): isolation checked by OwnerDevelopmentIntegrationTest.
            "GET /api/v1/portal/owner/development",
            "GET /api/v1/portal/communities",
            "GET /api/v1/portal/communities/{id}",
            "GET /api/v1/portal/unit-accounts/{id}",
            "GET /api/v1/portal/communities/{id}/resolutions",
            "GET /api/v1/portal/communities/{id}/audit",
            // Subsidy ends (requirement 048): isolation checked by SubsidizedHousingIntegrationTest.
            "GET /api/v1/portal/subsidy-ends",
            "POST /api/v1/portal/units/{unitId}/subsidy-end",
            // Unit page (requirement 058): isolation checked by UnitPageIntegrationTest.
            "GET /api/v1/portal/units/{unitId}",
            // Profile pictures (requirement 112): checked by ProfilePictureIntegrationTest.
            "PUT /api/v1/portal/me/picture",
            "DELETE /api/v1/portal/me/picture",
            "GET /api/v1/portal/me/picture",
            "GET /api/v1/portal/me/picture/version",
            "GET /api/v1/portal/properties/{propertyId}/units",
            // Requests (requirement 059): isolation checked by PortalRequestIntegrationTest.
            "GET /api/v1/portal/request-types",
            "GET /api/v1/portal/requests",
            "POST /api/v1/portal/requests",
            "GET /api/v1/portal/requests/{id}",
            "POST /api/v1/portal/requests/{id}/withdrawal",
            "POST /api/v1/portal/requests/{id}/messages",
            "POST /api/v1/portal/requests/{id}/attachments",
            "GET /api/v1/portal/requests/{id}/attachments/{documentId}",
            // Request types (requirement 061): isolation checked by RequestTypesIntegrationTest.
            "GET /api/v1/portal/leases/{leaseId}/occupants",
            "GET /api/v1/portal/leases/{leaseId}/confirmation-persons",
            // Meter readings (requirement 060): isolation checked by TenantMeterReadingIntegrationTest.
            "GET /api/v1/portal/meters",
            "GET /api/v1/portal/consumption",
            "POST /api/v1/portal/tickets/{id}/not-done",
            // Confirmations (requirement 185): scoped to the user's contact, checked by ConfirmationLinkIntegrationTest.
            "GET /api/v1/portal/confirmations",
            "POST /api/v1/portal/meters/check",
            "GET /api/v1/portal/reading-requests",
            "POST /api/v1/portal/meter-readings",
            // Tour state (requirement 052): isolation checked by TourIntegrationTest.
            "PUT /api/v1/portal/me/tour",
            // Portal language (requirement 087): isolation checked by LanguageIntegrationTest.
            "PUT /api/v1/portal/me/language",
            // Dispatches (requirement 092): isolation checked by DispatchIntegrationTest.
            "GET /api/v1/portal/dispatches",
            "GET /api/v1/portal/dispatches/summary",
            "POST /api/v1/portal/dispatches/{id}/read",
            "GET /api/v1/portal/dispatches/{id}/documents/{documentId}/content",
            // Picture groups (requirement 095): isolation checked by PictureGroupIntegrationTest.
            "GET /api/v1/portal/picture-groups",
            "GET /api/v1/portal/picture-groups/{id}/pictures/{documentId}/thumbnail",
            "GET /api/v1/portal/picture-groups/{id}/pictures/{documentId}/content",
            // Portal search (requirement 141): checked here.
            "GET /api/v1/portal/search",
            // Portal bell (requirement 145): isolation checked by PortalNotificationIntegrationTest.
            "GET /api/v1/portal/notifications",
            "GET /api/v1/portal/notifications/unread",
            "POST /api/v1/portal/notifications/{id}/read",
            "POST /api/v1/portal/notifications/read");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private PortalFixture a;
    private PortalFixture b;
    private String jonas;
    private String mia;
    private String other;
    private long miaDocument;
    private long miaContactDocument;
    private long miaTicket;
    private long otherDocument;

    @BeforeEach
    void setUp() {
        a = new PortalFixture(mvc, database, tokens);
        b = new PortalFixture(mvc, database, tokens);
        jonas = a.portalLogin(a.jonas);
        mia = a.portalLogin(a.mia);
        other = b.portalLogin(b.jonas);
        miaDocument = a.staffDocument("/api/v1/leases/" + a.leaseMia + "/documents", "Vertrag-Mia.pdf");
        a.share(miaDocument);
        miaContactDocument = a.staffDocument("/api/v1/contacts/" + a.mia + "/documents", "Ausweis-Mia.pdf");
        a.share(miaContactDocument);
        otherDocument = b.staffDocument("/api/v1/leases/" + b.leaseJonas + "/documents", "Vertrag-B.pdf");
        b.share(otherDocument);
        MvcTestResult created = a.post(mia, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %d, "title": "Mias Schaden", "urgent": false}
                """.formatted(a.leaseMia, a.flat2));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        miaTicket = ((Number) JsonPath.read(body(created), "$.ticket.id")).longValue();
    }

    @Test
    void meAndProfileAreTheOwnContact() {
        assertThat(a.get(jonas, "/api/v1/portal/me")).bodyJson().extractingPath("$.displayName")
                .isEqualTo("Schulz, Jonas");
        // The portal is logged out after the organization's time without activity too (requirement 113).
        assertThat(a.get(jonas, "/api/v1/portal/me")).bodyJson().extractingPath("$.sessionTimeoutMinutes")
                .isEqualTo(30);
        String profile = body(a.get(jonas, "/api/v1/portal/profile"));
        assertThat(JsonPath.<String>read(profile, "$.lastName")).isEqualTo("Schulz");
        assertThat(a.put(jonas, "/api/v1/portal/profile", """
                {"phoneMobile": "0170 1234567", "notifyDocuments": true, "notifyTickets": true,
                 "contactVersion": %d, "accountVersion": %d}
                """.formatted(JsonPath.<Integer>read(profile, "$.contactVersion"),
                JsonPath.<Integer>read(profile, "$.accountVersion")))).hasStatusOk();
        assertThat(JsonPath.<String>read(body(a.get(mia, "/api/v1/portal/profile")), "$.phoneMobile")).isNull();
        assertThat(JsonPath.<String>read(body(b.get(other, "/api/v1/portal/profile")), "$.phoneMobile")).isNull();
    }

    @Test
    void leasesAndAccountsOfOthersAreNotFound() {
        assertThat(JsonPath.<List<Integer>>read(body(a.get(jonas, "/api/v1/portal/leases")), "$[*].id"))
                .containsExactly((int) a.leaseJonas);
        assertThat(a.get(jonas, "/api/v1/portal/leases/" + a.leaseMia + "/account")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(jonas, "/api/v1/portal/leases/" + b.leaseJonas + "/account"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(other, "/api/v1/portal/leases/" + a.leaseJonas + "/account"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.get(jonas, "/api/v1/portal/leases/" + a.leaseMia + "/missing-rent"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(other, "/api/v1/portal/leases/" + a.leaseJonas + "/missing-rent"))
                .hasStatus(HttpStatus.NOT_FOUND);
        // Requirement 176: the keys of a lease only for its tenants.
        assertThat(a.get(jonas, "/api/v1/portal/leases/" + a.leaseJonas + "/keys")).hasStatusOk();
        assertThat(a.get(jonas, "/api/v1/portal/leases/" + a.leaseMia + "/keys")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(other, "/api/v1/portal/leases/" + a.leaseJonas + "/keys")).hasStatus(HttpStatus.NOT_FOUND);
        // Requirement 177: offers and appointments of other leases are neither listed nor booked; the booking and
        // cancellation themselves are tested in PortalAppointmentIntegrationTest.
        assertThat(b.get(other, "/api/v1/portal/appointment-offers")).bodyJson().extractingPath("$").asArray()
                .isEmpty();
        assertThat(b.get(other, "/api/v1/portal/appointments")).bodyJson().extractingPath("$").asArray().isEmpty();
        assertThat(b.post(other, "/api/v1/portal/appointment-offers/1/slots/1/booking", "{}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.post(other, "/api/v1/portal/appointments/1/cancellation", "{}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        // Requirement 184: only the reporter objects to "done" (the objection itself: ContractorLinkIntegrationTest).
        assertThat(b.post(other, "/api/v1/portal/tickets/" + miaTicket + "/not-done", "{\"text\": \"x\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.post(jonas, "/api/v1/portal/tickets/" + miaTicket + "/not-done", "{\"text\": \"x\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        // Requirement 183: only the months of the own leases' units (with data: ConsumptionInformationIntegrationTest).
        assertThat(b.get(other, "/api/v1/portal/consumption")).bodyJson().extractingPath("$").asArray().isEmpty();
    }

    @Test
    void documentsOfOthersAreNeitherListedNorDownloaded() {
        assertThat(a.get(jonas, "/api/v1/portal/documents")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(JsonPath.<List<String>>read(body(a.get(mia, "/api/v1/portal/documents")), "$.items[*].fileName"))
                .containsExactlyInAnyOrder("Vertrag-Mia.pdf", "Ausweis-Mia.pdf");
        for (long id : List.of(miaDocument, miaContactDocument, otherDocument)) {
            assertThat(a.get(jonas, "/api/v1/portal/documents/" + id + "/content")).hasStatus(HttpStatus.NOT_FOUND);
        }
        assertThat(b.get(other, "/api/v1/portal/documents/" + miaDocument + "/content"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(new String(a.get(mia, "/api/v1/portal/documents/" + miaDocument + "/content").getResponse()
                .getContentAsByteArray(), StandardCharsets.US_ASCII)).startsWith("%PDF");
    }

    @Test
    void searchFindsOnlyTheOwnDocumentsAndTickets() {
        // Mia finds her contract (case and accents ignored) and her damage report; Jonas and the other
        // organization find nothing of hers.
        String found = body(a.get(mia, "/api/v1/portal/search?q=VERTRAG"));
        assertThat(JsonPath.<List<String>>read(found, "$[*].kind")).containsExactly("DOCUMENT");
        assertThat(JsonPath.<List<String>>read(found, "$[0].hits[*].detail")).containsExactly("Vertrag-Mia.pdf");
        assertThat(JsonPath.<List<Integer>>read(body(a.get(mia, "/api/v1/portal/search?q=schäden")),
                "$[?(@.kind == 'TICKET')].hits[0].id")).containsExactly((int) miaTicket);
        assertThat(JsonPath.<List<Object>>read(body(a.get(jonas, "/api/v1/portal/search?q=Mia")), "$")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(body(b.get(other, "/api/v1/portal/search?q=Mia")), "$")).isEmpty();
        assertThat(a.get(mia, "/api/v1/portal/search?q=V")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void searchFindsOwnDocumentsByTheirText() {
        // Requirement 167, decision 443: the text of a shared document is searched as well, with the passage.
        for (long id : List.of(miaDocument, otherDocument)) {
            database.asOwner().execute("UPDATE document_text SET status = 'DONE', source = 'TEXT_LAYER', "
                    + "content = 'Die Rauchmelder in der Wohnung werden am 12. Januar geprüft.' WHERE document_id = ?",
                    id);
        }
        String found = body(a.get(mia, "/api/v1/portal/search?q=rauchmelder"));
        assertThat(JsonPath.<List<Integer>>read(found, "$[?(@.kind == 'DOCUMENT')].hits[*].id"))
                .containsExactly((int) miaDocument);
        assertThat(JsonPath.<String>read(found, "$[0].hits[0].passage"))
                .contains("\u27E6Rauchmelder\u27E7");
        assertThat(JsonPath.<List<Object>>read(body(a.get(jonas, "/api/v1/portal/search?q=rauchmelder")), "$"))
                .isEmpty();
    }

    @Test
    void ticketsOfOthersAreNotFoundAndCannotBeChanged() {
        assertThat(a.get(jonas, "/api/v1/portal/tickets")).bodyJson().extractingPath("$.length()").isEqualTo(0);
        assertThat(a.get(jonas, "/api/v1/portal/tickets/" + miaTicket)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(b.get(other, "/api/v1/portal/tickets/" + miaTicket)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.post(jonas, "/api/v1/portal/tickets/" + miaTicket + "/comments", "{\"text\": \"Hallo\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.upload(jonas, "/api/v1/portal/tickets/" + miaTicket + "/photos", "p.jpg", "image/jpeg",
                new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})).hasStatus(HttpStatus.NOT_FOUND);
        // Reporting on someone else's lease or unit.
        assertThat(a.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "unitId": %d, "title": "Fremd", "urgent": false}
                """.formatted(a.leaseMia, a.flat2))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.post(jonas, "/api/v1/portal/tickets", """
                {"leaseId": %d, "buildingId": %d, "title": "Fremd", "urgent": false}
                """.formatted(a.leaseJonas, b.building))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(JsonPath.<List<String>>read(body(a.get(mia, "/api/v1/portal/tickets")), "$[*].title"))
                .containsExactly("Mias Schaden");
    }

    @Test
    void requestsForOtherLeasesAreNotFound() {
        assertThat(a.post(jonas, "/api/v1/portal/profile/requests",
                "{\"leaseId\": %d, \"text\": \"Neue Adresse\"}".formatted(a.leaseMia)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(a.post(jonas, "/api/v1/portal/profile/requests",
                "{\"leaseId\": %d, \"text\": \"Neue Adresse\"}".formatted(a.leaseJonas)))
                .hasStatus(HttpStatus.ACCEPTED);
    }

    @Test
    void staffApiIsClosedToPortalLoginsAndPortalApiToStaff() {
        for (String uri : List.of("/api/v1/me", "/api/v1/leases/" + a.leaseJonas, "/api/v1/contacts",
                "/api/v1/documents/" + miaDocument, "/api/v1/tickets/" + miaTicket)) {
            assertThat(a.get(jonas, uri)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(a.get(a.manager, "/api/v1/portal/leases")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(a.get(a.manager, "/api/v1/portal/documents/" + miaDocument + "/content"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }
}
