package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * An organization with a property (one building, three flats), two tenants with their own lease each (Jonas Schulz
 * in WE 01 with email, Mia Wagner in WE 02 without) and a third flat without lease; portal logins are created on
 * demand.
 */
class PortalFixture {

    final MockMvcTester mvc;
    final TestDatabase database;
    final TestTokens tokens;
    final long tenant;
    final TestUser manager;
    final long propertyId;
    final long building;
    final long flat1;
    final long flat2;
    final long flat3;
    final long jonas;
    final long mia;
    final long leaseJonas;
    final long leaseMia;
    final LocalDate start = BusinessDays.today().withDayOfMonth(1);
    /** The name of the organization, random to keep organizations apart. */
    final String organization = "Portal " + UUID.randomUUID();

    PortalFixture(MockMvcTester mvc, TestDatabase database, TestTokens tokens) {
        this.mvc = mvc;
        this.database = database;
        this.tokens = tokens;
        tenant = database.createOrganization(organization);
        manager = database.createUser(tenant, "MANAGER");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        flat1 = unit("WE 01");
        flat2 = unit("WE 02");
        flat3 = unit("WE 03");
        jonas = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MR", "firstName": "Jonas", "lastName": "Schulz",
                 "email": "jonas@example.com"}
                """));
        mia = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"salutation\": \"MS\", \"firstName\": \"Mia\", \"lastName\": \"Wagner\"}"));
        leaseJonas = lease(jonas, flat1, start, null);
        leaseMia = lease(mia, flat2, start, null);
    }

    long unit(String name) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": 60}
                """.formatted(name, building)));
    }

    long lease(long contact, long unit, LocalDate from, LocalDate to) {
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "endDate": %s,
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 700.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 150.00}],
                 "deposit": {"type": "CASH", "amount": 2100.00}, "numberOfPersons": 1, "activate": true}
                """.formatted(propertyId, unit, from, to == null ? "null" : "\"" + to + "\"", contact)));
    }

    /** A portal login of the contact, created directly (the access flows are tested on their own). */
    String portalLogin(long contactId) {
        String subject = UUID.randomUUID().toString();
        database.asOwner().insertInto(PORTAL_ACCOUNT)
                .set(PORTAL_ACCOUNT.TENANT_ID, tenant)
                .set(PORTAL_ACCOUNT.CONTACT_ID, contactId)
                .set(PORTAL_ACCOUNT.SUBJECT, subject)
                .set(PORTAL_ACCOUNT.ACTIVATED_AT, OffsetDateTime.now())
                .set(PORTAL_ACCOUNT.CREATED_AT, OffsetDateTime.now())
                .set(PORTAL_ACCOUNT.UPDATED_AT, OffsetDateTime.now())
                .execute();
        return subject;
    }

    long accountId(String subject) {
        return database.asOwner().select(PORTAL_ACCOUNT.ID).from(PORTAL_ACCOUNT)
                .where(PORTAL_ACCOUNT.SUBJECT.eq(subject)).fetchSingle(PORTAL_ACCOUNT.ID);
    }

    MvcTestResult get(TestUser user, String uri) {
        return get(user.subject(), uri);
    }

    MvcTestResult get(String subject, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(subject)).exchange();
    }

    MvcTestResult post(TestUser user, String uri, String json) {
        return post(user.subject(), uri, json);
    }

    MvcTestResult post(String subject, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(subject))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    MvcTestResult put(TestUser user, String uri, String json) {
        return put(user.subject(), uri, json);
    }

    MvcTestResult put(String subject, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(subject))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    MvcTestResult delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user.subject())).exchange();
    }

    MvcTestResult upload(String subject, String uri, String fileName, String contentType, byte[] content) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(subject))
                .multipart().file(new MockMultipartFile("file", fileName, contentType, content)).exchange();
    }

    /** Uploads a document as staff (not shared) and returns its ID. */
    long staffDocument(String uri, String fileName) {
        return id(mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager.subject()))
                .multipart()
                .file(new MockMultipartFile("file", fileName, "application/pdf",
                        "%PDF-1.4 portal test".getBytes(StandardCharsets.US_ASCII)))
                .param("category", "CONTRACT")
                .exchange());
    }

    /** Shares a document with the portal as staff. */
    void share(long documentId) {
        int version = JsonPath.read(body(get(manager, "/api/v1/documents/" + documentId)), "$.version");
        assertThat(put(manager, "/api/v1/documents/" + documentId + "/portal-visibility",
                "{\"visible\": true, \"version\": %d}".formatted(version))).hasStatusOk();
    }

    String bearer(String subject) {
        return "Bearer " + tokens.forSubject(subject, "Portal User", subject + "@example.com");
    }

    static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    static byte[] bytes(MvcTestResult result) {
        return result.getResponse().getContentAsByteArray();
    }
}
