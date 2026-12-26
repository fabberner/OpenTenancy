package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.shared.time.BusinessDays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Correspondence language (requirement 057, decisions 161-163): organization language, the language of a contact,
 * the first tenant deciding for a lease, the preview in both languages, and an English letter with a German copy.
 */
@IntegrationTest
class CorrespondenceLanguageIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private CorrespondenceLanguages languages;

    @Autowired
    private org.opentenancy.templates.EmailTemplates emailTemplates;

    private long tenant;
    private TestUser admin;
    private TestUser manager;
    private long lease;
    private long clarke;
    private long schulz;

    @BeforeEach
    void createLeaseWithAnEnglishAndAGermanTenant() {
        tenant = database.createOrganization("Languages " + UUID.randomUUID());
        admin = database.createUser(tenant, "ADMIN");
        manager = database.createUser(tenant, "MANAGER");
        long property = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + property)),
                "$.buildings[0].id")).longValue();
        clarke = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MS", "firstName": "Emma", "lastName": "Clarke",
                 "email": "emma-%s@example.org", "correspondenceLanguage": "en"}
                """.formatted(UUID.randomUUID())));
        schulz = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MR", "firstName": "Jonas", "lastName": "Schulz"}
                """));
        long unit = id(post(manager, "/api/v1/properties/" + property + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"},
                 {"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 750}], "activate": true}
                """.formatted(property, unit, BusinessDays.today().minusYears(1).withDayOfMonth(1), clarke, schulz)));
    }

    @Test
    void organizationAndContactLanguagesDecideAndTheFirstTenantWins() {
        assertThat(get(manager, "/api/v1/organization")).bodyJson().extractingPath("$.language").isEqualTo("de");
        assertThat(get(manager, "/api/v1/contacts/" + clarke)).bodyJson()
                .extractingPath("$.correspondenceLanguage").isEqualTo("en");

        TenantContext.callWithTenant(tenant, () -> {
            assertThat(languages.forContact(schulz)).isEqualTo(Language.DE);
            assertThat(languages.lease(lease)).isEqualTo(new CorrespondenceLanguages.LeaseLanguage(Language.EN,
                    true));
            return null;
        });

        int version = JsonPath.read(body(get(admin, "/api/v1/organization")), "$.version");
        String name = JsonPath.read(body(get(admin, "/api/v1/organization")), "$.name");
        assertThat(put(admin, "/api/v1/organization", """
                {"name": "%s", "language": "en", "version": %d}""".formatted(name, version))).hasStatusOk()
                .bodyJson().extractingPath("$.language").isEqualTo("en");
        TenantContext.callWithTenant(tenant, () -> {
            assertThat(languages.forContact(schulz)).isEqualTo(Language.EN);
            return null;
        });
        assertThat(put(admin, "/api/v1/organization", """
                {"name": "%s", "language": "fr", "version": %d}""".formatted(name, version + 1)))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    /** Portal emails follow the contact's language (requirement 057); the unsubscribe hint stays. */
    @Test
    void portalNotificationsAreWrittenInTheContactsLanguage() {
        var email = TenantContext.callWithTenant(tenant, () -> emailTemplates.portalNotification(
                org.opentenancy.templates.EmailTemplates.Notification.DOCUMENT, "Demo GmbH",
                "https://example.com/portal/documents", languages.forContact(clarke).locale()));

        assertThat(email.subject()).isEqualTo("New document in the portal: Demo GmbH");
        assertThat(email.text()).startsWith("Hello,").contains("a new document is waiting for you in the portal.")
                .endsWith("You can switch off this notification in the portal under \"Profile\".");
    }

    @Test
    void theLetterIsPreviewedInTheTenantsLanguageAndSentWithAGermanCopy() {
        String json = body(get(manager, "/api/v1/letter-templates"));
        List<Map<String, Object>> english = JsonPath.read(json,
                "$[?(@.code == 'MOVE_IN_CONFIRMATION' && @.language == 'en')]");
        assertThat(english).hasSize(1);
        List<String> englishCodes = JsonPath.read(json, "$[?(@.language == 'en')].code");
        assertThat(englishCodes).hasSize(ShippedTemplates.ENGLISH.size() + ShippedTemplates.CIRCULARS_ENGLISH.size());
        int templateId = ((Number) english.getFirst().get("id")).intValue();
        String subject = (String) english.getFirst().get("subject");
        String text = (String) english.getFirst().get("body");

        String draft = """
                {"templateId": %d, "subject": %s, "body": %s, "leaseId": %d%s}""";
        assertThat(post(manager, "/api/v1/letters/preview", draft.formatted(templateId, quote(subject), quote(text),
                lease, ""))).hasStatusOk().bodyJson().satisfies(preview -> {
                    preview.assertThat().extractingPath("$.language").isEqualTo("en");
                    preview.assertThat().extractingPath("$.recipientLanguage").isEqualTo("en");
                    preview.assertThat().extractingPath("$.mixedLanguages").isEqualTo(true);
                    preview.assertThat().extractingPath("$.recipient[0]").isEqualTo("Ms Emma Clarke");
                    preview.assertThat().extractingPath("$.paragraphs[0].spans[0].text")
                            .isEqualTo("Dear Ms Clarke, dear Mr Schulz,");
                });
        assertThat(post(manager, "/api/v1/letters/preview", draft.formatted(templateId, quote(subject), quote(text),
                lease, ", \"language\": \"de\""))).hasStatusOk().bodyJson()
                .extractingPath("$.paragraphs[0].spans[0].text")
                .isEqualTo("Sehr geehrte Frau Clarke, sehr geehrter Herr Schulz,");

        MvcTestResult written = post(manager, "/api/v1/letters", """
                {"draft": %s, "channel": "EMAIL", "attachGermanCopy": true}""".formatted(draft.formatted(
                templateId, quote(subject), quote(text), lease, "")));
        assertThat(written).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(letter -> {
            letter.assertThat().extractingPath("$.letter.language").isEqualTo("en");
            letter.assertThat().extractingPath("$.letter.germanCopyDocumentId").isNotNull();
        });
        long letterId = ((Number) JsonPath.read(body(written), "$.letter.id")).longValue();
        var email = database.asOwner().fetchOne(
                "SELECT language, cardinality(attachment_ids) AS attachments, text FROM outgoing_email "
                        + "WHERE source = 'LETTER' AND source_id = ?", letterId);
        assertThat(email.get("language", String.class)).isEqualTo("en");
        assertThat(email.get("attachments", Integer.class)).isEqualTo(2);
        assertThat(email.get("text", String.class)).startsWith("Dear Ms Clarke, dear Mr Schulz,");

        // Own text without template has no German version.
        assertThat(post(manager, "/api/v1/letters", """
                {"draft": {"subject": "Own", "body": "Text", "leaseId": %d, "language": "en"}, "channel": "POST",
                 "attachGermanCopy": true}""".formatted(lease))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private MvcTestResult put(TestUser user, String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.getBytes(StandardCharsets.UTF_8)).exchange();
    }

    private String bearer(TestUser user) {
        return "Bearer " + tokens.forSubject(user.subject());
    }

    private static long id(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
