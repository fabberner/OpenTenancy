package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.CONFIRMATION_RECIPIENT;
import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.jobs.NightlyJobs;
import org.opentenancy.shared.time.BusinessDays;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Reminder after 7 days and expiry after 14 days (requirement 185, decision 534), with the sending day moved back. */
@IntegrationTest
class ConfirmationJobIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private ConfirmationJob job;

    @Autowired
    private NightlyJobs nightly;

    private TestUser manager;

    private String bearer() {
        return "Bearer " + tokens.forSubject(manager.subject(), "Manager", manager.subject() + "@example.com");
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer()).contentType(MediaType.APPLICATION_JSON)
                .content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private static long id(MvcTestResult result) {
        assertThat(result.getResponse().getStatus()).as(body(result)).isBetween(200, 299);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private void sentDaysAgo(long recipient, int days) {
        database.asOwner().update(CONFIRMATION_RECIPIENT)
                .set(CONFIRMATION_RECIPIENT.SENT_AT, OffsetDateTime.now().minusDays(days))
                .where(CONFIRMATION_RECIPIENT.ID.eq(recipient)).execute();
    }

    private String status(long recipient) {
        return database.asOwner().select(CONFIRMATION_RECIPIENT.STATUS).from(CONFIRMATION_RECIPIENT)
                .where(CONFIRMATION_RECIPIENT.ID.eq(recipient)).fetchSingle(CONFIRMATION_RECIPIENT.STATUS);
    }

    private int emails(long tenant) {
        return database.asOwner().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(tenant),
                OUTGOING_EMAIL.SOURCE.eq("CONFIRMATION"));
    }

    @Test
    void remindsAfterSevenDaysAndExpiresAfterFourteen() throws IOException {
        long tenant = database.createOrganization("Bestätigung " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        long property = id(post("/api/v1/properties", """
                {"name": "Ahornhof", "address": {"street": "Ahornweg", "houseNumber": "5",
                 "zipCode": "10115", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(mvc.get().uri("/api/v1/properties/" + property)
                .header(HttpHeaders.AUTHORIZATION, bearer()).exchange()), "$.buildings[0].id")).longValue();
        long unit = id(post("/api/v1/properties/" + property + "/units",
                "{\"type\": \"APARTMENT\", \"name\": \"WE 01\", \"buildingId\": %d, \"areaSqm\": 60}"
                        .formatted(building)));
        long contact = id(post("/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Pia", "lastName": "Klein", "email": "pia@example.com"}
                """));
        long lease = id(post("/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 600.00}], "numberOfPersons": 1, "activate": true}
                """.formatted(property, unit, BusinessDays.today().withDayOfMonth(1), contact)));
        byte[] pdf;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(out);
            pdf = out.toByteArray();
        }
        long documentId = id(mvc.post().uri("/api/v1/leases/" + lease + "/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer())
                .multipart().file(new MockMultipartFile("file", "Schlüsselquittung.pdf", "application/pdf", pdf))
                .param("category", "PROTOCOL").exchange());
        MvcTestResult sent = post("/api/v1/confirmations", """
                {"kind": "KEY_RECEIPT", "documentId": %d, "leaseId": %d, "recipientContactIds": [%d]}
                """.formatted(documentId, lease, contact));
        long recipient = ((Number) JsonPath.read(body(sent), "$.recipients[0].id")).longValue();
        assertThat(emails(tenant)).isEqualTo(1);

        sentDaysAgo(recipient, 6);
        nightly.runNow(job);
        assertThat(emails(tenant)).isEqualTo(1);

        sentDaysAgo(recipient, 8);
        nightly.runNow(job);
        nightly.runNow(job);
        assertThat(emails(tenant)).isEqualTo(2);
        assertThat(status(recipient)).isEqualTo("SENT");

        sentDaysAgo(recipient, 15);
        nightly.runNow(job);
        nightly.runNow(job);
        assertThat(status(recipient)).isEqualTo("EXPIRED");
        // Whoever sent it learns that nobody answered, once (decision 598).
        assertThat(database.asOwner().select(NOTIFICATION.RECORD_TABLE, NOTIFICATION.RECORD_ID).from(NOTIFICATION)
                .where(NOTIFICATION.TENANT_ID.eq(tenant), NOTIFICATION.KIND.eq("CONFIRMATION_EXPIRED"),
                        NOTIFICATION.USER_ID.eq(manager.userId()))
                .fetch(n -> n.value1() + "/" + n.value2())).containsExactly("lease/" + lease);
        assertThat(emails(tenant)).isEqualTo(2);
    }
}
