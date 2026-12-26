package org.opentenancy.portal;

import static org.opentenancy.jooq.Tables.LETTER;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PORTAL_ACCESS;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.portal.PortalFixture.body;
import static org.opentenancy.portal.PortalFixture.id;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.jobs.NightlyJobs;
import org.opentenancy.shared.time.BusinessDays;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Portal access (requirement 027, decisions 89 and 90): invitations by email, access codes in letters, redeeming,
 * wrong attempts, deactivation by staff and automatically, and the separation of staff and portal logins (ADR-019).
 */
@IntegrationTest
class PortalAccessIntegrationTest {

    private static final Pattern LINK_TOKEN = Pattern.compile("/portal/join\\?token=([A-Za-z0-9_-]+)");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private PortalJob job;

    @Autowired
    private NightlyJobs nightly;

    private PortalFixture f;

    @BeforeEach
    void setUp() {
        f = new PortalFixture(mvc, database, tokens);
    }

    @Test
    void invitationByEmailLetsTheTenantInAndIsUsedOnce() {
        assertThat(f.get(f.manager, status(f.jonas))).bodyJson().extractingPath("$.status").isEqualTo("NONE");

        assertThat(f.post(f.manager, status(f.jonas) + "/invitation", "{}")).hasStatusOk().bodyJson()
                .extractingPath("$.openAccessKind").isEqualTo("EMAIL");
        String text = database.asOwner().select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(f.tenant), OUTGOING_EMAIL.SOURCE.eq("PORTAL"))
                .fetchSingle(OUTGOING_EMAIL.TEXT);
        Matcher link = LINK_TOKEN.matcher(text);
        assertThat(link.find()).isTrue();
        String token = link.group(1);

        String login = UUID.randomUUID().toString();
        assertThat(f.get(login, "/api/v1/portal/me")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(f.post(login, "/api/v1/portal-access/lookup", token(token))).hasStatusOk().bodyJson()
                .extractingPath("$.organizationName").asString().startsWith("Portal ");
        assertThat(f.post(login, "/api/v1/portal-access/redemption", token(token))).hasStatusOk();

        assertThat(f.get(login, "/api/v1/portal/me")).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.displayName").isEqualTo("Schulz, Jonas");
            json.assertThat().extractingPath("$.tenant").isEqualTo(true);
            json.assertThat().extractingPath("$.owner").isEqualTo(false);
        });
        assertThat(f.get(f.manager, status(f.jonas))).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("ACTIVE");
            json.assertThat().extractingPath("$.openAccessKind").isNull();
        });
        assertThat(f.post(UUID.randomUUID().toString(), "/api/v1/portal-access/redemption", token(token)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("PORTAL_ACCESS_INVALID");
    }

    @Test
    void accessCodeIsTypedInAnyFormAndExpires() {
        String code = JsonPath.read(body(f.post(f.manager, status(f.mia) + "/access-code", "{}")), "$.code");
        assertThat(code).matches("PM-[2-9A-HJKMNP-Z]{4}-[2-9A-HJKMNP-Z]{4}");
        String typed = code.substring(3).replace("-", " ").toLowerCase();

        String login = UUID.randomUUID().toString();
        assertThat(f.post(login, "/api/v1/portal-access/redemption", token(typed))).hasStatusOk();
        assertThat(f.get(login, "/api/v1/portal/me")).bodyJson().extractingPath("$.displayName")
                .isEqualTo("Wagner, Mia");

        String second = JsonPath.read(body(f.post(f.manager, status(f.jonas) + "/access-code", "{}")), "$.code");
        String third = JsonPath.read(body(f.post(f.manager, status(f.jonas) + "/access-code", "{}")), "$.code");
        // A new code replaces the open one.
        assertThat(f.post(UUID.randomUUID().toString(), "/api/v1/portal-access/lookup", token(second)))
                .hasStatus(HttpStatus.CONFLICT);
        database.asOwner().update(PORTAL_ACCESS).set(PORTAL_ACCESS.EXPIRES_AT, OffsetDateTime.now().minusMinutes(1))
                .where(PORTAL_ACCESS.CONTACT_ID.eq(f.jonas)).execute();
        assertThat(f.post(UUID.randomUUID().toString(), "/api/v1/portal-access/redemption", token(third)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("PORTAL_ACCESS_INVALID");
    }

    @Test
    void fiveWrongCodesBlockTheLoginForAnHour() {
        String code = JsonPath.read(body(f.post(f.manager, status(f.jonas) + "/access-code", "{}")), "$.code");
        String login = UUID.randomUUID().toString();
        for (int i = 0; i < 5; i++) {
            assertThat(f.post(login, "/api/v1/portal-access/lookup", token("PM-2222-222" + (i + 2))))
                    .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                    .isEqualTo("PORTAL_ACCESS_INVALID");
        }
        assertThat(f.post(login, "/api/v1/portal-access/redemption", token(code)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("PORTAL_TOO_MANY_ATTEMPTS");
        // Other logins are not affected.
        assertThat(f.post(UUID.randomUUID().toString(), "/api/v1/portal-access/redemption", token(code)))
                .hasStatusOk();
    }

    @Test
    void staffAndPortalLoginsAreSeparate() {
        String code = JsonPath.read(body(f.post(f.manager, status(f.jonas) + "/access-code", "{}")), "$.code");
        assertThat(f.post(f.manager, "/api/v1/portal-access/redemption", token(code)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("PORTAL_LOGIN_IS_STAFF");
        assertThat(f.get(f.manager, "/api/v1/portal/me")).hasStatus(HttpStatus.FORBIDDEN);

        String portal = f.portalLogin(f.mia);
        assertThat(f.get(portal, "/api/v1/me")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(f.get(portal, "/api/v1/leases/" + f.leaseMia)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(f.get(portal, "/api/v1/contacts/" + f.mia + "/portal")).hasStatus(HttpStatus.FORBIDDEN);

        // A portal login cannot join an organization as staff.
        TestUser admin = database.createUser(f.tenant, "ADMIN");
        assertThat(f.post(admin, "/api/v1/invitations",
                "{\"email\": \"new@example.com\", \"roles\": [\"READONLY\"]}")).hasStatus(HttpStatus.CREATED);
        String invitation = database.asOwner().select(OUTGOING_EMAIL.TEXT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(f.tenant), OUTGOING_EMAIL.SOURCE.eq("INVITATION"))
                .fetchSingle(OUTGOING_EMAIL.TEXT);
        Matcher link = Pattern.compile("invitation\\?token=([A-Za-z0-9_-]+)").matcher(invitation);
        assertThat(link.find()).isTrue();
        assertThat(f.post(portal, "/api/v1/invitations/acceptance", token(link.group(1))))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("PORTAL_LOGIN_IS_STAFF");
    }

    @Test
    void onlyTenantsAndOwnersWithEmailAreInvited() {
        assertThat(f.post(f.manager, status(f.mia) + "/invitation", "{}")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("NO_EMAIL_ADDRESS");
        long stranger = id(f.post(f.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"lastName\": \"Fremd\", \"email\": \"fremd@example.com\"}"));
        assertThat(f.post(f.manager, status(stranger) + "/access-code", "{}")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("PORTAL_NO_RELATION");
        assertThat(f.get(f.manager, status(999_999_999L))).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void permissionsAndDeactivationByStaff() {
        TestUser reader = database.createUser(f.tenant, "READONLY");
        TestUser clerk = database.createUser(f.tenant, "CLERK");
        assertThat(f.post(reader, status(f.jonas) + "/access-code", "{}")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(f.post(clerk, status(f.jonas) + "/access-code", "{}")).hasStatus(HttpStatus.CREATED);

        String login = f.portalLogin(f.jonas);
        int version = JsonPath.read(body(f.get(reader, status(f.jonas))), "$.version");
        assertThat(f.post(clerk, status(f.jonas) + "/deactivation", "{\"version\": %d}".formatted(version)))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(f.post(f.manager, status(f.jonas) + "/deactivation", "{\"version\": %d}".formatted(version)))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("DEACTIVATED");
                    json.assertThat().extractingPath("$.deactivation").isEqualTo("STAFF");
                    json.assertThat().extractingPath("$.openAccessKind").isNull();
                });
        assertThat(f.get(login, "/api/v1/portal/me")).hasStatus(HttpStatus.FORBIDDEN);

        // A new code reactivates the account, also with the same login.
        String code = JsonPath.read(body(f.post(clerk, status(f.jonas) + "/access-code", "{}")), "$.code");
        assertThat(f.post(login, "/api/v1/portal-access/redemption", token(code))).hasStatusOk();
        assertThat(f.get(login, "/api/v1/portal/me")).hasStatusOk();
        // The login of another contact's account cannot take over this one.
        String miaLogin = f.portalLogin(f.mia);
        String next = JsonPath.read(body(f.post(clerk, status(f.jonas) + "/access-code", "{}")), "$.code");
        assertThat(f.post(miaLogin, "/api/v1/portal-access/redemption", token(next)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("PORTAL_LOGIN_TAKEN");
    }

    @Test
    void accountsAreDeactivatedSixMonthsAfterTheLastLeaseEnded() {
        long old = id(f.post(f.manager, "/api/v1/contacts", "{\"kind\": \"PERSON\", \"lastName\": \"Alt\"}"));
        long recent = id(f.post(f.manager, "/api/v1/contacts", "{\"kind\": \"PERSON\", \"lastName\": \"Neu\"}"));
        LocalDate today = BusinessDays.today();
        f.lease(old, f.unit("WE 10"), today.minusYears(3), today.minusMonths(7));
        f.lease(recent, f.unit("WE 11"), today.minusYears(3), today.minusMonths(5));
        String oldLogin = f.portalLogin(old);
        String recentLogin = f.portalLogin(recent);
        String current = f.portalLogin(f.jonas);
        backdate(oldLogin, recentLogin, current);

        nightly.runNow(job);

        assertThat(f.get(oldLogin, "/api/v1/portal/me")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(f.get(f.manager, status(old))).bodyJson().extractingPath("$.deactivation").isEqualTo("AUTOMATIC");
        assertThat(f.get(recentLogin, "/api/v1/portal/me")).hasStatusOk();
        assertThat(f.get(current, "/api/v1/portal/me")).hasStatusOk();
    }

    @Test
    void letterPlaceholderCreatesCodesWhenWrittenButNotInThePreview() {
        long templateId = JsonPath.<List<Integer>>read(body(f.get(f.manager, "/api/v1/letter-templates")),
                "$[?(@.code == 'TENANT_LETTER')].id").getFirst();
        String draft = """
                {"templateId": %d, "subject": "Ihr Zugang {{portal.accessCode}}",
                 "body": "Ihr Zugangscode: {{ portal.accessCode }}", "leaseId": %d}
                """.formatted(templateId, f.leaseJonas);
        assertThat(f.post(f.manager, "/api/v1/letters/preview", draft)).hasStatusOk().bodyJson()
                .extractingPath("$.subject").isEqualTo("Ihr Zugang PM-XXXX-XXXX");
        assertThat(f.get(f.manager, status(f.jonas))).bodyJson().extractingPath("$.openAccessKind").isNull();

        MvcTestResult written = f.post(f.manager, "/api/v1/letters",
                "{\"draft\": %s, \"channel\": \"POST\"}".formatted(draft));
        assertThat(written).hasStatus(HttpStatus.CREATED);
        long letterId = ((Number) JsonPath.read(body(written), "$.letter.id")).longValue();
        String subject = database.asOwner().select(LETTER.SUBJECT).from(LETTER).where(LETTER.ID.eq(letterId))
                .fetchSingle(LETTER.SUBJECT);
        assertThat(subject).matches("Ihr Zugang PM-[A-Z0-9]{4}-[A-Z0-9]{4}");
        assertThat(f.get(f.manager, status(f.jonas))).bodyJson().extractingPath("$.openAccessKind")
                .isEqualTo("CODE");
        String login = UUID.randomUUID().toString();
        assertThat(f.post(login, "/api/v1/portal-access/redemption", token(subject.substring(11))))
                .hasStatusOk();
        // The letter itself is shared with the tenant (decision 92).
        assertThat(f.get(login, "/api/v1/portal/documents")).bodyJson().extractingPath("$.items[0].category")
                .isEqualTo("LETTER");
    }

    @Test
    void accessLetterIsWrittenFiledAndCarriesAWorkingCode() {
        MvcTestResult written = f.post(f.manager, status(f.jonas) + "/access-letter", "{}");
        assertThat(written).hasStatus(HttpStatus.CREATED);
        long letterId = ((Number) JsonPath.read(body(written), "$.letter.id")).longValue();
        var letter = database.asOwner().select(LETTER.SUBJECT, LETTER.BODY, LETTER.CONTACT_ID, LETTER.DOCUMENT_ID)
                .from(LETTER).where(LETTER.ID.eq(letterId)).fetchSingle();
        assertThat(letter.value1()).startsWith("Ihr Zugang zum Online-Portal von Portal ");
        assertThat(letter.value3()).isEqualTo(f.jonas);
        assertThat(letter.value4()).isNotNull();
        assertThat(letter.value2()).contains("/portal/join");
        Matcher code = Pattern.compile("PM-[A-Z0-9]{4}-[A-Z0-9]{4}").matcher(letter.value2());
        assertThat(code.find()).isTrue();
        assertThat(f.get(f.manager, status(f.jonas))).bodyJson().extractingPath("$.openAccessKind")
                .isEqualTo("CODE");
        assertThat(f.post(UUID.randomUUID().toString(), "/api/v1/portal-access/redemption", token(code.group())))
                .hasStatusOk();

        long stranger = id(f.post(f.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Sam\", \"lastName\": \"Stranger\"}"));
        assertThat(f.post(f.manager, status(stranger) + "/access-letter", "{}")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("PORTAL_NO_RELATION");
    }

    /** Requirement 217 L9, decision 617: the access code letter needs a postal address. */
    @Test
    void accessLetterGoesToTheUnitOfATenantWithoutAddressAndIsRefusedWithoutAnyAddress() throws IOException {
        // Jonas has no address of his own but one current lease: the letter goes to his flat.
        MvcTestResult written = f.post(f.manager, status(f.jonas) + "/access-letter", "{}");
        assertThat(written).hasStatus(HttpStatus.CREATED);
        long documentId = database.asOwner().select(LETTER.DOCUMENT_ID).from(LETTER)
                .where(LETTER.ID.eq(((Number) JsonPath.read(body(written), "$.letter.id")).longValue()))
                .fetchSingle(LETTER.DOCUMENT_ID);
        MvcTestResult pdf = f.get(f.manager, "/api/v1/documents/" + documentId + "/content");
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            assertThat(new PDFTextStripper().getText(document)).contains("Lindenstraße 12");
        }

        // An owner without address is refused; the open code of the owner stays valid.
        long olivia = id(f.post(f.manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"salutation\": \"MS\", \"firstName\": \"Olivia\", \"lastName\": \"Ahorn\"}"));
        database.asOwner().insertInto(OWNERSHIP).set(OWNERSHIP.TENANT_ID, f.tenant)
                .set(OWNERSHIP.PROPERTY_ID, f.propertyId).set(OWNERSHIP.OWNER_CONTACT_ID, olivia)
                .set(OWNERSHIP.SHARE_NUMERATOR, 1).set(OWNERSHIP.SHARE_DENOMINATOR, 1).execute();
        String code = JsonPath.read(body(f.post(f.manager, status(olivia) + "/access-code", "{}")), "$.code");
        int letters = database.asOwner().fetchCount(LETTER, LETTER.TENANT_ID.eq(f.tenant));
        int codes = database.asOwner().fetchCount(PORTAL_ACCESS, PORTAL_ACCESS.CONTACT_ID.eq(olivia));
        assertThat(f.post(f.manager, status(olivia) + "/access-letter", "{}")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("NO_POSTAL_ADDRESS");
        assertThat(database.asOwner().fetchCount(LETTER, LETTER.TENANT_ID.eq(f.tenant))).isEqualTo(letters);
        assertThat(database.asOwner().fetchCount(PORTAL_ACCESS, PORTAL_ACCESS.CONTACT_ID.eq(olivia)))
                .isEqualTo(codes);
        assertThat(f.post(UUID.randomUUID().toString(), "/api/v1/portal-access/redemption", token(code)))
                .hasStatusOk();
    }

    @Test
    void ownersGetTheOwnerInvitationAndTenantsTheTenantOne() {
        long olivia = id(f.post(f.manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MS", "firstName": "Olivia", "lastName": "Ahorn",
                 "email": "olivia@example.com"}
                """));
        database.asOwner().insertInto(OWNERSHIP).set(OWNERSHIP.TENANT_ID, f.tenant)
                .set(OWNERSHIP.PROPERTY_ID, f.propertyId).set(OWNERSHIP.OWNER_CONTACT_ID, olivia)
                .set(OWNERSHIP.SHARE_NUMERATOR, 1).set(OWNERSHIP.SHARE_DENOMINATOR, 1).execute();
        assertThat(f.post(f.manager, status(olivia) + "/invitation", "{}")).hasStatusOk();
        assertThat(f.post(f.manager, status(f.jonas) + "/invitation", "{}")).hasStatusOk();

        List<String> subjects = database.asOwner().select(OUTGOING_EMAIL.SUBJECT).from(OUTGOING_EMAIL)
                .where(OUTGOING_EMAIL.TENANT_ID.eq(f.tenant), OUTGOING_EMAIL.SOURCE.eq("PORTAL"))
                .orderBy(OUTGOING_EMAIL.ID).fetch(OUTGOING_EMAIL.SUBJECT);
        assertThat(subjects).hasSize(2);
        assertThat(subjects.get(0)).startsWith("Einladung in das Eigentümerportal");
        assertThat(subjects.get(1)).startsWith("Einladung in das Mieterportal");
    }

    private void backdate(String... subjects) {
        database.asOwner().update(PORTAL_ACCOUNT)
                .set(PORTAL_ACCOUNT.ACTIVATED_AT, OffsetDateTime.now().minusYears(1))
                .where(PORTAL_ACCOUNT.SUBJECT.in(subjects)).execute();
    }

    private static String status(long contactId) {
        return "/api/v1/contacts/" + contactId + "/portal";
    }

    private static String token(String value) {
        return "{\"token\": \"" + value + "\"}";
    }
}
