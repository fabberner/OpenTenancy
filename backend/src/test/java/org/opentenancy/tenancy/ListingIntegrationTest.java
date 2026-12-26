package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.APPLICANT;
import static org.opentenancy.jooq.Tables.APPLICANT_DOCUMENT;
import static org.opentenancy.jooq.Tables.AUDIT_ENTRY;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LISTING;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.opentenancy.documents.DocumentFiles;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.shared.jobs.NightlyJobs;
import org.opentenancy.shared.time.BusinessDays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Re-letting via the REST API (requirement 180, decisions 500–506, ADR-054). */
@IntegrationTest
class ListingIntegrationTest {

    private static final Pattern APPLICATION_LINK = Pattern.compile("/application/([A-Za-z0-9_-]{40,60})");
    private static final byte[] PDF = "%PDF-1.4\n%test\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private ListingService service;

    @Autowired
    private ApplicantDeletionJob job;

    @Autowired
    private NightlyJobs nightly;

    @Autowired
    private DocumentFiles files;

    private long tenant;
    private String organization;
    private TestUser manager;
    private TestUser accountant;
    private TestUser reader;
    private long propertyId;
    private long unitId;
    private String address;

    @BeforeEach
    void createUnit() {
        organization = "Re-letting " + UUID.randomUUID();
        tenant = database.createOrganization(organization);
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        reader = database.createUser(tenant, "READONLY");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unitId = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"buildingId": %d, "name": "WE 03", "type": "APARTMENT", "areaSqm": 62.5, "heatedAreaSqm": 62.5,
                 "numberOfRooms": 2}
                """.formatted(building)));
        // Every test uses its own address for the rate limit.
        address = "10.%d.%d.%d".formatted((int) (tenant % 200), (int) (Math.random() * 200),
                (int) (Math.random() * 200));
    }

    @Test
    void thePublicPageWorksWithoutLoginWarnsAboutEnergyDetailsAndStops() {
        long listing = createListing(false);
        assertThat(get(manager, "/api/v1/listings/" + listing)).bodyJson()
                .extractingPath("$.data.missingEnergy").asArray().contains("kind", "class");
        String link = (String) JsonPath.read(body(post(manager, "/api/v1/listings/" + listing + "/publication",
                "{}")), "$.link");
        String token = link.substring(link.lastIndexOf('/') + 1);
        assertThat(get(manager, "/api/v1/listings/" + listing + "/link")).bodyJson().extractingPath("$.link")
                .isEqualTo(link);

        assertThat(mvc.get().uri("/api/v1/public/listings/" + token).exchange()).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.title").isEqualTo("Helle 2-Zimmer-Wohnung");
                    json.assertThat().extractingPath("$.energyWarning").asString().contains("§ 87 GEG");
                    json.assertThat().extractingPath("$.organization").isNotNull();
                });
        assertThat(mvc.get().uri("/api/v1/public/listings/" + "x".repeat(43)).exchange())
                .hasStatus(HttpStatus.NOT_FOUND);

        // Applications: consent is required; a filled honeypot is accepted and ignored.
        assertThat(apply(token, "Mia", "mia@example.org", true, "")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(apply(token, "Bot", "bot@example.org", true, "https://spam.example")).hasStatus(
                HttpStatus.ACCEPTED);
        assertThat(apply(token, "Ohne", "ohne@example.org", false, "")).hasStatus(HttpStatus.BAD_REQUEST);
        // The same answer for an unknown link.
        assertThat(apply("y".repeat(43), "Mia", "mia@example.org", true, "")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(database.asOwner().fetchCount(APPLICANT, APPLICANT.TENANT_ID.eq(tenant))).isEqualTo(1);
        // A second enquiry with the same email changes nothing: anybody could enter it.
        assertThat(apply(token, "Fremd", "MIA@example.org", true, "")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(database.asOwner().fetchCount(APPLICANT, APPLICANT.TENANT_ID.eq(tenant))).isEqualTo(1);
        assertThat(get(reader, "/api/v1/listings/" + listing + "/applicants")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].firstName").isEqualTo("Mia");
            json.assertThat().extractingPath("$[0].status").isEqualTo("NEW");
        });

        // Rate limit per address: five enquiries per hour.
        assertThat(apply(token, "Sechs", "sechs@example.org", true, "")).hasStatus(HttpStatus.TOO_MANY_REQUESTS);

        assertThat(mvc.delete().uri("/api/v1/listings/" + listing + "/publication")
                .header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange()).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(mvc.get().uri("/api/v1/public/listings/" + token).exchange()).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(reader, "/api/v1/listings/" + listing + "/publication", "{}"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void aPictureWithAnActiveTypeIsOnlyADownloadInASandbox() {
        // A "picture" that is an HTML page, as an import before requirement 188 could store it (ADR-060).
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String key = tenant + "/" + UUID.randomUUID();
        files.storeAt(key, new java.io.ByteArrayInputStream(html), html.length, "text/html");
        long picture = database.asOwner().insertInto(DOCUMENT).set(DOCUMENT.TENANT_ID, tenant)
                .set(DOCUMENT.PROPERTY_ID, propertyId).set(DOCUMENT.FILE_NAME, "Wohnzimmer.html")
                .set(DOCUMENT.MIME_TYPE, "text/html").set(DOCUMENT.SIZE_BYTES, (long) html.length)
                .set(DOCUMENT.SHA256, "0".repeat(64)).set(DOCUMENT.STORAGE_KEY, key).set(DOCUMENT.CATEGORY, "PICTURE")
                .returning(DOCUMENT.ID).fetchOne(DOCUMENT.ID);
        long listing = createListing(true);
        database.asOwner().update(LISTING).set(LISTING.PICTURE_IDS, new Long[] {picture})
                .where(LISTING.ID.eq(listing)).execute();
        post(manager, "/api/v1/listings/" + listing + "/publication", "{}");

        MvcTestResult served = mvc.get().uri("/api/v1/public/listings/" + listingToken(listing) + "/pictures/"
                + picture).exchange();
        assertThat(served).hasStatusOk();
        assertThat(served.getResponse().getHeader("Content-Disposition")).startsWith("attachment");
        assertThat(served.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(served.getResponse().getHeader("Content-Security-Policy")).isEqualTo("default-src 'none'; sandbox");
    }

    @Test
    void stagesTwoAndThreeOnlyAfterTheStaffActionAndProofsOnlyWithPersonalDataRead() {
        long listing = createListing(true);
        String token = publishAndApply(listing, "Mia", "mia@example.org");
        long applicant = applicantId(listing, 0);

        assertThat(get(manager, "/api/v1/applicants/" + applicant + "/link")).bodyJson().extractingPath("$.link")
                .asString().endsWith("/application/" + token);
        assertThat(get(reader, "/api/v1/applicants/" + applicant + "/link")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.get().uri("/api/v1/public/applications/" + token).exchange()).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("NEW");
                    json.assertThat().extractingPath("$.disclosureOpen").isEqualTo(false);
                    json.assertThat().extractingPath("$.documentsOpen").isEqualTo(false);
                });
        String disclosure = """
                {"adults": 2, "children": 1, "netIncome": 3850.00, "employment": "EMPLOYED", "pets": "CAT"}
                """;
        assertThat(publicPut("/api/v1/public/applications/" + token + "/disclosure", disclosure))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(post(manager, "/api/v1/applicants/" + applicant + "/disclosure-request", "{}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("APPLICANT_STAGE");

        assertThat(put(manager, "/api/v1/applicants/" + applicant + "/status",
                "{\"status\": \"VIEWED\", \"version\": 0}")).hasStatusOk();
        assertThat(post(manager, "/api/v1/applicants/" + applicant + "/disclosure-request", "{}")).hasStatusOk();
        assertThat(publicPut("/api/v1/public/applications/" + token + "/disclosure", disclosure))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(manager, "/api/v1/applicants/" + applicant)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DISCLOSED");
            json.assertThat().extractingPath("$.disclosure.netIncome").isEqualTo(3850.0);
            json.assertThat().extractingPath("$.disclosure.pets").isEqualTo("CAT");
        });
        // Without PERSONAL_DATA_READ the self-disclosure is not shown.
        assertThat(get(accountant, "/api/v1/applicants/" + applicant)).bodyJson()
                .extractingPath("$.disclosure").isNull();

        // Stage 3 only for the shortlisted applicant after the request.
        assertThat(upload(token, "INCOME")).hasStatus(HttpStatus.CONFLICT);
        assertThat(post(manager, "/api/v1/applicants/" + applicant + "/documents-request", "{}"))
                .hasStatus(HttpStatus.CONFLICT);
        int version = JsonPath.read(body(get(manager, "/api/v1/applicants/" + applicant)), "$.version");
        assertThat(put(manager, "/api/v1/applicants/" + applicant + "/status",
                "{\"status\": \"SHORTLISTED\", \"version\": %d}".formatted(version))).hasStatusOk();
        assertThat(post(manager, "/api/v1/applicants/" + applicant + "/documents-request", "{}")).hasStatusOk();
        assertThat(upload(token, "INCOME")).hasStatusOk();
        long document = ((Number) JsonPath.read(body(get(manager, "/api/v1/applicants/" + applicant)),
                "$.documents[0].id")).longValue();
        assertThat(get(manager, "/api/v1/applicants/" + applicant + "/documents/" + document)).hasStatusOk();
        assertThat(get(accountant, "/api/v1/applicants/" + applicant + "/documents/" + document))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(mvc.post().uri("/api/v1/public/applications/" + token + "/documents?kind=INCOME")
                .multipart().file(new MockMultipartFile("file", "x.exe", "application/octet-stream",
                        new byte[] {1, 2, 3})).exchange()).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void viewingsAreBookedUntilFullAndTheSelectionBecomesADraftLease() {
        long listing = createListing(true);
        String mia = publishAndApply(listing, "Mia", "mia@example.org");
        String token = listingToken(listing);
        apply(token, "Paul", "paul@example.org", true, "");
        String paul = applicationToken("paul@example.org");
        long miaId = applicantId(listing, 0);
        long paulId = applicantId(listing, 1);

        // Ad text with the energy details and the link; the exposé as PDF.
        assertThat(get(reader, "/api/v1/listings/" + listing + "/ad-text")).bodyJson().extractingPath("$.text")
                .asString().contains("Helle 2-Zimmer-Wohnung", "Energieverbrauchsausweis", "112,4 kWh",
                        "Fernwärme", "/listing/" + token).doesNotContain("§ 87 GEG");
        MvcTestResult expose = get(reader, "/api/v1/listings/" + listing + "/expose.pdf");
        assertThat(expose).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);
        // Requirement 217, L38: the text of the exposé stays as it is.
        GoldenText.assertMatches(DocumentType.EXPOSE, "de", expose.getResponse().getContentAsByteArray(),
                GoldenText.values(Map.of("organization", organization, "token", token),
                        GoldenText.dates("available", BusinessDays.today().plusDays(14)),
                        GoldenText.dates("today", LocalDate.now(ListingService.BERLIN))));

        Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        String viewings = body(post(manager, "/api/v1/listings/" + listing + "/viewings", """
                {"startsAt": "%s", "endsAt": "%s", "capacity": 1}
                """.formatted(start, start.plus(30, ChronoUnit.MINUTES))));
        long viewing = ((Number) JsonPath.read(viewings, "$[0].id")).longValue();
        long appointment = ((Number) JsonPath.read(viewings, "$[0].appointmentId")).longValue();
        assertThat(get(manager, "/api/v1/appointments/" + appointment)).hasStatusOk().bodyJson()
                .extractingPath("$.title").asString().contains("WE 03");

        // Not invited yet: no booking.
        assertThat(book(mia, viewing)).hasStatus(HttpStatus.CONFLICT);
        assertThat(post(manager, "/api/v1/listings/" + listing + "/invitations",
                "{\"applicantIds\": [%d, %d]}".formatted(miaId, paulId))).hasStatusOk().bodyJson()
                .extractingPath("$.count").isEqualTo(2);
        assertThat(book(mia, viewing)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(book(paul, viewing)).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("VIEWING_FULL");
        assertThat(mvc.get().uri("/api/v1/public/applications/" + mia).exchange()).bodyJson()
                .extractingPath("$.viewingId").isEqualTo((int) viewing);

        // Select Mia with a further tenant: contacts and a draft lease with the listing's amounts.
        String selection = body(post(manager, "/api/v1/applicants/" + miaId + "/selection", """
                {"furtherTenants": [{"firstName": "Tom", "lastName": "Berg", "email": "tom@example.org"}]}
                """));
        long lease = ((Number) JsonPath.read(selection, "$.leaseId")).longValue();
        assertThat((List<?>) JsonPath.read(selection, "$.contactIds")).hasSize(2);
        assertThat(get(manager, "/api/v1/leases/" + lease)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DRAFT");
            json.assertThat().extractingPath("$.startDate").isEqualTo(BusinessDays.today().plusDays(14).toString());
            json.assertThat().extractingPath("$.rentTerms[0].components[?(@.type == 'BASE_RENT')].amount")
                    .asArray().containsExactly(780.0);
            json.assertThat().extractingPath("$.deposit.amount").isEqualTo(2340.0);
            json.assertThat().extractingPath("$.parties[*].role").asArray().containsOnly("TENANT").hasSize(2);
        });
        assertThat(get(manager, "/api/v1/listings/" + listing)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("LET");
            json.assertThat().extractingPath("$.leaseId").isEqualTo((int) lease);
        });

        // Rejections to the others, without reasons.
        assertThat(post(manager, "/api/v1/listings/" + listing + "/rejections", "{}")).bodyJson()
                .extractingPath("$.count").isEqualTo(1);
        assertThat(database.asOwner().select(OUTGOING_EMAIL.SUBJECT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant), OUTGOING_EMAIL.SOURCE_ID.eq(paulId),
                        OUTGOING_EMAIL.SOURCE.eq("APPLICATION"))
                .fetch(OUTGOING_EMAIL.SUBJECT)).anySatisfy(s -> assertThat(s).startsWith("Ihre Bewerbung"));
    }

    @Test
    void theDeletionJobRemovesRejectedApplicantsSixMonthsAfterTheLeaseWasActivated() {
        long listing = createListing(true);
        publishAndApply(listing, "Mia", "mia@example.org");
        String token = listingToken(listing);
        assertThat(apply(token, "Paul", "paul@example.org", true, "")).hasStatus(HttpStatus.ACCEPTED);
        assertThat(apply(token, "Ina", "ina@example.org", true, "")).hasStatus(HttpStatus.ACCEPTED);
        long miaId = applicantId(listing, 0);
        long paulId = applicantId(listing, 1);
        long inaId = applicantId(listing, 2);

        // Ina withdraws: deleted after 30 days.
        String ina = applicationToken("ina@example.org");
        assertThat(mvc.post().uri("/api/v1/public/applications/" + ina + "/withdrawal").exchange())
                .hasStatus(HttpStatus.NO_CONTENT);
        long lease = ((Number) JsonPath.read(body(post(manager, "/api/v1/applicants/" + miaId + "/selection",
                "{}")), "$.leaseId")).longValue();
        post(manager, "/api/v1/listings/" + listing + "/rejections", "{}");
        int version = JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.version");
        assertThat(post(manager, "/api/v1/leases/" + lease + "/activate", "{\"version\": %d}".formatted(version)))
                .hasStatusOk();

        LocalDate today = LocalDate.now(ListingService.BERLIN);
        assertThat(deleteOn(today.plusDays(31))).isEqualTo(1);
        assertThat(remaining()).containsExactlyInAnyOrder(miaId, paulId);
        assertThat(deleteOn(today.plusMonths(6).minusDays(1))).isZero();
        assertThat(deleteOn(today.plusMonths(6))).isEqualTo(1);
        assertThat(remaining()).containsExactly(miaId);
        assertThat(database.asOwner().fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.TENANT_ID.eq(tenant),
                OUTGOING_EMAIL.SOURCE.eq("APPLICATION"), OUTGOING_EMAIL.SOURCE_ID.in(paulId, inaId))).isZero();
        // The change history keeps no names of deleted applicants.
        assertThat(database.asOwner().select(AUDIT_ENTRY.CHANGES).from(AUDIT_ENTRY)
                .where(AUDIT_ENTRY.TENANT_ID.eq(tenant), AUDIT_ENTRY.TABLE_NAME.eq("applicant"))
                .fetch(r -> r.value1().data())).noneMatch(c -> c.contains("Paul") || c.contains("paul@"));
        assertThat(database.asOwner().fetchCount(APPLICANT_DOCUMENT, APPLICANT_DOCUMENT.TENANT_ID.eq(tenant)))
                .isZero();
        assertThat(nightly.runNow(job)).isGreaterThanOrEqualTo(0);
    }

    @Test
    void aUnitWithARunningLeaseWithoutEndCannotBeListed() {
        long contact = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Jonas", "lastName": "Schulz"}
                """));
        id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2024-01-01",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 700}], "activate": true}
                """.formatted(propertyId, unitId, contact)));
        assertThat(get(manager, "/api/v1/units/" + unitId + "/listing-defaults")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("UNIT_NOT_AVAILABLE");
    }

    // Helpers

    private long createListing(boolean energy) {
        assertThat(get(manager, "/api/v1/units/" + unitId + "/listing-defaults")).hasStatusOk();
        String energyJson = energy ? """
                , "energy": {"kind": "CONSUMPTION", "value": 112.4, "source": "Fernwärme", "year": 1965,
                             "efficiencyClass": "D"}""" : "";
        return id(post(manager, "/api/v1/listings", """
                {"unitId": %d, "listing": {"title": "Helle 2-Zimmer-Wohnung", "availableFrom": "%s",
                 "baseRent": 780.00, "utilityPrepayment": 160.00, "heatingPrepayment": 90.00, "deposit": 2340.00,
                 "description": "Ruhige Lage", "features": ["Balkon", "Einbauküche"]%s}}
                """.formatted(unitId, BusinessDays.today().plusDays(14), energyJson)));
    }

    private String publishAndApply(long listing, String name, String email) {
        post(manager, "/api/v1/listings/" + listing + "/publication", "{}");
        assertThat(apply(listingToken(listing), name, email, true, "")).hasStatus(HttpStatus.ACCEPTED);
        return applicationToken(email);
    }

    private String listingToken(long listing) {
        String link = JsonPath.read(body(get(manager, "/api/v1/listings/" + listing + "/link")), "$.link");
        return link.substring(link.lastIndexOf('/') + 1);
    }

    /** The personal link from the newest email to the address. */
    private String applicationToken(String email) {
        String text = database.asOwner().select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(tenant), OUTGOING_EMAIL.SOURCE.eq("APPLICATION"),
                        OUTGOING_EMAIL.RECIPIENTS.containsIgnoreCase(email))
                .orderBy(OUTGOING_EMAIL.ID.desc()).limit(1).fetchOne(OUTGOING_EMAIL.TEXT);
        Matcher matcher = APPLICATION_LINK.matcher(text);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private long applicantId(long listing, int index) {
        return ((Number) JsonPath.read(body(get(manager, "/api/v1/listings/" + listing + "/applicants")),
                "$[" + index + "].id")).longValue();
    }

    private int deleteOn(LocalDate day) {
        return TenantContext.callWithTenant(tenant, () -> service.deleteDueApplicants(day));
    }

    private List<Long> remaining() {
        return database.asOwner().select(APPLICANT.ID).from(APPLICANT).where(APPLICANT.TENANT_ID.eq(tenant))
                .fetch(APPLICANT.ID);
    }

    private MvcTestResult apply(String token, String firstName, String email, boolean consent, String honeypot) {
        return mvc.post().uri("/api/v1/public/listings/" + token + "/applications")
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"firstName": "%s", "lastName": "Muster", "email": "%s", "consent": %s, "website": "%s",
                         "preferredTime": "abends"}
                        """.formatted(firstName, email, consent, honeypot)).exchange();
    }

    private MvcTestResult book(String token, long viewing) {
        return publicPut("/api/v1/public/applications/" + token + "/viewing",
                "{\"viewingId\": %d}".formatted(viewing));
    }

    private MvcTestResult upload(String token, String kind) {
        return mvc.post().uri("/api/v1/public/applications/" + token + "/documents?kind=" + kind)
                .multipart().file(new MockMultipartFile("file", "gehalt.pdf", "application/pdf", PDF)).exchange();
    }

    private MvcTestResult publicPut(String uri, String json) {
        return mvc.put().uri(uri).contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
