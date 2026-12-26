package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.LETTER;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.icegreen.greenmail.util.GreenMail;
import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.time.BusinessDays;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import jakarta.mail.Address;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Templates, letters, email dispatch and serial letters via the REST API (requirement 019). */
@IntegrationTest
class LetterIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private EmailJob job;

    @Autowired
    private GreenMail greenMail;

    private final LocalDate today = BusinessDays.today();
    private String organization;
    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long building;
    private long lease;
    private String mia;
    private long miaId;

    @BeforeEach
    void createLease() throws Exception {
        greenMail.purgeEmailFromAllMailboxes();
        organization = "Letters " + UUID.randomUUID();
        tenant = database.createOrganization(organization);
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        mia = "mia-" + UUID.randomUUID() + "@example.org";
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        miaId = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MS", "firstName": "Mia", "lastName": "Schulz", "email": "%s"}
                """.formatted(mia)));
        long jonasId = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "MR", "firstName": "Jonas", "lastName": "Schulz"}
                """));
        lease = lease("WE 01", today.minusYears(4).withDayOfMonth(1), "700.00", miaId, jonasId);
    }

    @Test
    void templatesAreShippedEditableAndReset() {
        Map<String, Integer> shipped = template("TENANT_LETTER");
        assertThat(JsonPath.<List<String>>read(body(get(accountant, "/api/v1/letter-templates")), "$[*].code"))
                .contains("TENANT_LETTER", "CONTACT_LETTER", "APPOINTMENT", "CONTRACTOR_ORDER",
                        "SUBLEASE_PERMISSION", "MOVE_IN_CONFIRMATION", "RENT_INCREASE_INDEX",
                        "RENT_INCREASE_COMPARATIVE");
        assertThat(get(accountant, "/api/v1/letter-templates/placeholders")).bodyJson()
                .extractingPath("$[?(@.category == 'RENT_INCREASE')].keys[*]").asArray().contains("increase.newRent");

        String url = "/api/v1/letter-templates/" + shipped.get("id");
        assertThat(put(manager, url, templateJson("TENANT", "Hallo {{ticket.reference}}", 0)))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("UnknownPlaceholder");
        assertThat(put(manager, url, templateJson("CONTACT", "Hallo", 0))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(accountant, url, templateJson("TENANT", "Hallo", 0))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(manager, url, templateJson("TENANT", "Hallo {{tenant.names}}", 0))).hasStatusOk()
                .bodyJson().extractingPath("$.body").isEqualTo("Hallo {{tenant.names}}");
        assertThat(post(manager, url + "/reset", "{\"version\": 1}")).hasStatusOk().bodyJson()
                .extractingPath("$.body").asString().contains("[Ihr Text]");
        assertThat(delete(manager, url + "?version=2")).hasStatus(HttpStatus.CONFLICT);

        // The editor check (requirement 054): findings with position, nothing saved; readers may not use it.
        String check = "{\"category\": \"TENANT\", \"subject\": \"Betreff\", \"body\": \"Hallo\\n{{ticket.title}}\"}";
        assertThat(post(manager, "/api/v1/letter-templates/check", check)).hasStatusOk().bodyJson()
                .extractingPath("$.body[0]").isEqualTo(Map.of("line", 2, "column", 1, "severity", "ERROR",
                        "code", "UNKNOWN_PLACEHOLDER", "params", Map.of("name", "ticket.title")));
        assertThat(post(database.createUser(tenant, "READONLY"), "/api/v1/letter-templates/check", check))
                .hasStatus(HttpStatus.FORBIDDEN);

        long own = id(post(manager, "/api/v1/letter-templates", templateJson("GENERAL", "Hallo {{recipient.name}}",
                null)));
        assertThat(delete(manager, "/api/v1/letter-templates/" + own + "?version=0"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void aShippedTemplateIsSwitchedOffAndOnInBothLanguages() {
        // Requirement 222 (decision 638): the setup assistant switches a standard template as a whole.
        String url = "/api/v1/letter-templates/shipped/TENANT_LETTER/active";
        assertThat(put(accountant, url, "{\"active\": false}")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(put(manager, "/api/v1/letter-templates/shipped/NOT_THERE/active", "{\"active\": false}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(put(manager, url, "{}")).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(put(manager, url, "{\"active\": false}")).hasStatus(HttpStatus.NO_CONTENT);
        String json = body(get(manager, "/api/v1/letter-templates"));
        assertThat(JsonPath.<List<Boolean>>read(json, "$[?(@.code == 'TENANT_LETTER')].active"))
                .hasSize(2).containsOnly(false);
        assertThat(JsonPath.<List<Boolean>>read(json, "$[?(@.code == 'CONTACT_LETTER')].active"))
                .containsOnly(true);

        assertThat(put(manager, url, "{\"active\": true}")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(JsonPath.<List<Boolean>>read(body(get(manager, "/api/v1/letter-templates")),
                "$[?(@.code == 'TENANT_LETTER')].active")).hasSize(2).containsOnly(true);
    }

    @Test
    void lettersReachThePortalUnlessTheOrganizationSwitchesItOff() {
        // Requirement 136, decision 374: shared when written; with the setting off, the letter stays internal.
        Map<String, Integer> appointment = template("APPOINTMENT");
        String draft = draft(appointment.get("id"), "Termin", "{\"leaseId\": " + lease + "}");
        long shared = ((Number) JsonPath.read(body(post(manager, "/api/v1/letters",
                "{\"draft\": %s, \"channel\": \"POST\"}".formatted(draft))), "$.letter.documentId")).longValue();
        assertThat(portalAudience(shared)).isEqualTo("TENANTS");

        TestUser admin = database.createUser(tenant, "ADMIN");
        int version = JsonPath.read(body(get(admin, "/api/v1/organization")), "$.version");
        String name = JsonPath.read(body(get(admin, "/api/v1/organization")), "$.name");
        assertThat(put(admin, "/api/v1/organization", """
                {"name": "%s", "showLettersInPortal": false, "version": %d}""".formatted(name, version)))
                .hasStatusOk().bodyJson().extractingPath("$.showLettersInPortal").isEqualTo(false);
        long internal = ((Number) JsonPath.read(body(post(manager, "/api/v1/letters",
                "{\"draft\": %s, \"channel\": \"POST\"}".formatted(draft))), "$.letter.documentId")).longValue();
        assertThat(portalAudience(internal)).isEqualTo("NONE");
    }

    @Test
    void theListIsFilteredByPropertyContactAndPeriod() {
        // Requirement 218, decision 619: a lease letter belongs to the lease's property and to its tenants.
        long leaseLetter = letter(template("APPOINTMENT").get("id"), "{\"leaseId\": " + lease + "}");
        long toMia = letter(template("CONTACT_LETTER").get("id"), "{\"contactId\": " + miaId + "}");
        long kai = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Kai", "lastName": "Berg"}
                """));
        long toKai = letter(template("CONTACT_LETTER").get("id"), "{\"contactId\": " + kai + "}");

        assertThat(letterIds("propertyId=" + propertyId)).containsExactly(leaseLetter);
        assertThat(letterIds("contactId=" + miaId)).containsExactlyInAnyOrder(leaseLetter, toMia);
        assertThat(letterIds("contactId=" + kai)).containsExactly(toKai);

        // Written at 00:30 in Berlin on 1 March, which is still 28 February in UTC: both limits are days of Berlin.
        // The trigger would keep the time of writing.
        database.asOwner().transaction(tx -> {
            tx.dsl().execute("ALTER TABLE letter DISABLE TRIGGER audit_fields");
            tx.dsl().execute("UPDATE letter SET created_at = '2026-02-28T23:30:00Z' WHERE id = ?", toMia);
            tx.dsl().execute("ALTER TABLE letter ENABLE TRIGGER audit_fields");
        });
        assertThat(letterIds("contactId=" + miaId + "&from=2026-03-01&to=2026-03-01")).containsExactly(toMia);
        assertThat(letterIds("contactId=" + miaId + "&to=2026-02-28")).isEmpty();
        assertThat(letterIds("contactId=" + miaId + "&from=2026-03-02")).containsExactly(leaseLetter);
        assertThat(letterIds("from=" + today + "&to=" + today)).containsExactlyInAnyOrder(leaseLetter, toKai);
    }

    private long letter(Integer templateId, String target) {
        return ((Number) JsonPath.read(body(post(manager, "/api/v1/letters",
                "{\"draft\": %s, \"channel\": \"POST\"}".formatted(draft(templateId, "Hinweis", target)))),
                "$.letter.id")).longValue();
    }

    private List<Long> letterIds(String query) {
        List<Number> ids = JsonPath.read(body(get(accountant, "/api/v1/letters?size=50&" + query)), "$.items[*].id");
        return ids.stream().map(Number::longValue).toList();
    }

    private String portalAudience(long documentId) {
        return database.asOwner().fetchSingle("SELECT portal_audience FROM document WHERE id = ?", documentId)
                .into(String.class);
    }

    @Test
    void lettersAreArchivedAndEmailedToTheTenantsWithAnAddress() throws Exception {
        Map<String, Integer> appointment = template("APPOINTMENT");
        String draft = draft(appointment.get("id"), "Termin am **Montag**", "{\"leaseId\": " + lease + "}");

        assertThat(post(accountant, "/api/v1/letters/preview", draft)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.recipient").asArray().containsExactly("Frau Mia Schulz",
                    "Herr Jonas Schulz", "Lindenstraße 12", "10969 Berlin");
            json.assertThat().extractingPath("$.subject").isEqualTo("Terminankündigung für WE 01");
            json.assertThat().extractingPath("$.paragraphs[0].spans[0].text")
                    .isEqualTo("Sehr geehrte Frau Schulz, sehr geehrter Herr Schulz,");
            json.assertThat().extractingPath("$.paragraphs[2].spans[1].bold").isEqualTo(true);
            json.assertThat().extractingPath("$.emails").asArray().containsExactly(mia);
            json.assertThat().extractingPath("$.withoutEmail").asArray().containsExactly("Jonas Schulz");
            json.assertThat().extractingPath("$.missing").asArray().isEmpty();
        });

        // By post: the PDF is a letter document of the lease.
        MvcTestResult byPost = post(accountant, "/api/v1/letters", "{\"draft\": %s, \"channel\": \"POST\"}"
                .formatted(draft));
        assertThat(byPost).hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.letter.emailStatus").isNull();
        // Requirement 217, L38: the text of the letter stays as it is.
        int letterId = JsonPath.read(body(byPost), "$.letter.id");
        MvcTestResult letterPdf = get(accountant, "/api/v1/letters/pdf?ids=" + letterId);
        assertThat(letterPdf).hasStatusOk();
        GoldenText.assertMatches(DocumentType.LETTER, "de", letterPdf.getResponse().getContentAsByteArray(),
                golden());
        assertThat(get(manager, "/api/v1/leases/" + lease + "/documents?category=LETTER")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);

        // By email: queued, sent by the job with the PDF attached, to the tenant with an address.
        MvcTestResult byEmail = post(accountant, "/api/v1/letters", "{\"draft\": %s, \"channel\": \"EMAIL\"}"
                .formatted(draft));
        assertThat(byEmail).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.letter.emailStatus").isEqualTo("QUEUED");
            json.assertThat().extractingPath("$.withoutEmail").asArray().containsExactly("Jonas Schulz");
        });
        assertThat(job.run()).isPositive();

        MimeMessage[] received = Arrays.stream(greenMail.getReceivedMessages())
                .filter(m -> recipients(m).contains(mia)).toArray(MimeMessage[]::new);
        assertThat(received).hasSize(1);
        assertThat(received[0].getSubject()).isEqualTo("Terminankündigung für WE 01");
        assertThat(plainText(received[0].getContent())).contains("Termin am Montag")
                .startsWith("Sehr geehrte Frau Schulz, sehr geehrter Herr Schulz,");
        MimeMultipart content = (MimeMultipart) received[0].getContent();
        assertThat(content.getCount()).isEqualTo(2);
        assertThat(content.getBodyPart(1).getFileName()).startsWith("Brief-").endsWith(".pdf");
        assertThat(get(accountant, "/api/v1/emails?source=LETTER&leaseId=" + lease)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("SENT");
            json.assertThat().extractingPath("$.items[0].recipients").asArray().containsExactly(mia);
            json.assertThat().extractingPath("$.items[0].attempts").isEqualTo(1);
        });
        // Requirement 134: the outbox is searched by subject and recipient; one email opens with text and attachment.
        assertThat(get(accountant, "/api/v1/emails?q=" + "Terminankündigung für WE"))
                .bodyJson().extractingPath("$.items[*].recipients[0]").asArray().contains(mia);
        assertThat(get(accountant, "/api/v1/emails?q=" + "no-such-subject-" + UUID.randomUUID()))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        long sent = ((Number) JsonPath.read(body(get(accountant, "/api/v1/emails?source=LETTER&leaseId=" + lease)),
                "$.items[0].id")).longValue();
        assertThat(get(accountant, "/api/v1/emails/" + sent)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.email.subject").isEqualTo("Terminankündigung für WE 01");
            json.assertThat().extractingPath("$.text").asString().contains("Termin am Montag");
            json.assertThat().extractingPath("$.attachments[0].fileName").asString().startsWith("Brief-");
        });
        assertThat(get(manager, "/api/v1/letters?leaseId=" + lease)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(2);
            json.assertThat().extractingPath("$.items[0].emailStatus").isEqualTo("SENT");
            json.assertThat().extractingPath("$.items[0].templateName").isEqualTo("Terminankündigung");
        });

        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(post(reader, "/api/v1/letters", "{\"draft\": %s, \"channel\": \"POST\"}".formatted(draft)))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(stranger, "/api/v1/letters?leaseId=" + lease)).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);
        assertThat(post(stranger, "/api/v1/letters/preview", draft(null, "x", "{\"leaseId\": " + lease + "}")))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void failedEmailsAreGivenUpAfterAllAttemptsReportedAndCanBeRetried() {
        Map<String, Integer> letterTemplate = template("TENANT_LETTER");
        String draft = draft(letterTemplate.get("id"), "Hallo", "{\"leaseId\": " + lease + "}");
        MvcTestResult written = post(manager, "/api/v1/letters", "{\"draft\": %s, \"channel\": \"EMAIL\"}"
                .formatted(draft));
        long document = ((Number) JsonPath.read(body(written), "$.letter.documentId")).longValue();
        long letter = ((Number) JsonPath.read(body(written), "$.letter.id")).longValue();
        // Without its attachment the email cannot be sent.
        assertThat(delete(manager, "/api/v1/documents/" + document + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);

        for (int attempt = 1; attempt <= EmailFailure.MAX_ATTEMPTS; attempt++) {
            job.run();
            database.asOwner().update(OUTGOING_EMAIL).set(OUTGOING_EMAIL.NEXT_ATTEMPT_AT, OffsetDateTime.now()
                    .minusMinutes(1)).where(OUTGOING_EMAIL.SOURCE_ID.eq(letter)).execute();
        }
        String emails = "/api/v1/emails?source=LETTER&sourceId=" + letter;
        assertThat(get(manager, emails)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("FAILED");
            json.assertThat().extractingPath("$.items[0].attempts").isEqualTo(EmailFailure.MAX_ATTEMPTS);
            json.assertThat().extractingPath("$.items[0].lastError").asString().doesNotContain(mia);
        });
        // Requirement 209: who sent the letter is told, nobody else.
        assertThat(get(manager, "/api/v1/notifications")).bodyJson()
                .extractingPath("$.items[?(@.kind == 'EMAIL_FAILED')].params.count").asArray().containsExactly("1");
        assertThat(get(accountant, "/api/v1/notifications")).bodyJson()
                .extractingPath("$.items[?(@.kind == 'EMAIL_FAILED')]").asArray().isEmpty();
        long email = ((Number) JsonPath.read(body(get(manager, emails)), "$.items[0].id")).longValue();
        int version = JsonPath.read(body(get(manager, emails)), "$.items[0].version");
        assertThat(post(accountant, "/api/v1/emails/" + email + "/retry", "{\"version\": %d}".formatted(version)))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("QUEUED");
                    json.assertThat().extractingPath("$.attempts").isEqualTo(0);
                });
        assertThat(post(accountant, "/api/v1/emails/" + email + "/retry", "{\"version\": %d}"
                .formatted(version + 1))).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void lettersAreFilteredByDeliveryStatus() {
        // Requirement 221, decision 634; the period of the list came with requirement 218.
        String draft = draft(template("TENANT_LETTER").get("id"), "Hallo", "{\"leaseId\": " + lease + "}");
        letter(draft, "POST");
        long failed = letter(draft, "EMAIL");
        long queued = letter(draft, "EMAIL");
        database.asOwner().update(OUTGOING_EMAIL).set(OUTGOING_EMAIL.STATUS, "FAILED")
                .where(OUTGOING_EMAIL.SOURCE_ID.eq(failed), OUTGOING_EMAIL.SOURCE.eq("LETTER")).execute();
        // Written on 2 January in Berlin, to combine the status with the period.
        database.asOwner().transaction(tx -> {
            tx.dsl().execute("SET LOCAL session_replication_role = replica");
            tx.dsl().update(LETTER).set(LETTER.CREATED_AT, OffsetDateTime.parse("2027-01-02T10:00:00Z"))
                    .where(LETTER.ID.eq(queued)).execute();
        });

        String list = "leaseId=" + lease;
        // A status lists only email letters with that delivery status; post letters have none.
        assertThat(letterIds(list + "&emailStatus=FAILED")).containsExactly(failed);
        assertThat(letterIds(list + "&emailStatus=QUEUED")).containsExactly(queued);
        assertThat(letterIds(list + "&emailStatus=SENT")).isEmpty();
        assertThat(letterIds(list + "&emailStatus=QUEUED&to=2027-01-01")).isEmpty();
        assertThat(letterIds(list + "&emailStatus=QUEUED&from=2027-01-02")).containsExactly(queued);
    }

    private long letter(String draft, String channel) {
        MvcTestResult written = post(manager, "/api/v1/letters", "{\"draft\": %s, \"channel\": \"%s\"}"
                .formatted(draft, channel));
        assertThat(written).hasStatus(HttpStatus.CREATED);
        return ((Number) JsonPath.read(body(written), "$.letter.id")).longValue();
    }

    @Test
    void contractorOrdersRentIncreasesAndSerialLetters() {
        // Contractor order: to the ticket's contractor, archived with the ticket and shown in its history.
        String vendorMail = "auftrag-" + UUID.randomUUID() + "@example.org";
        long vendor = id(post(manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Sanitär Meyer GmbH", "email": "%s"}
                """.formatted(vendorMail)));
        long ticket = id(post(manager, "/api/v1/tickets", """
                {"propertyId": %d, "buildingId": %d, "title": "Rohrbruch", "priority": "URGENT",
                 "reportedAt": "%s", "vendorContactId": %d, "costLimit": 500.00}
                """.formatted(propertyId, building, today, vendor)));
        Map<String, Integer> order = template("CONTRACTOR_ORDER");
        assertThat(post(manager, "/api/v1/letters/preview", draft(order.get("id"), null, "{\"ticketId\": "
                + ticket + "}"))).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.subject").isEqualTo("Auftrag T-000001: Rohrbruch");
                    json.assertThat().extractingPath("$.recipient[0]").isEqualTo("Sanitär Meyer GmbH");
                    json.assertThat().extractingPath("$.paragraphs[0].spans[0].text")
                            .isEqualTo("Sehr geehrte Damen und Herren,");
                });
        assertThat(post(manager, "/api/v1/letters", "{\"draft\": %s, \"channel\": \"EMAIL\"}".formatted(
                draft(order.get("id"), null, "{\"ticketId\": " + ticket + "}")))).hasStatus(HttpStatus.CREATED);
        assertThat(get(manager, "/api/v1/tickets/" + ticket + "/events")).bodyJson()
                .extractingPath("$[0].type").isEqualTo("LETTER");
        assertThat(get(manager, "/api/v1/tickets/" + ticket + "/documents")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
        // A contractor order cannot go to a lease.
        assertThat(post(manager, "/api/v1/letters/preview", draft(order.get("id"), null, "{\"leaseId\": "
                + lease + "}"))).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code")
                .isEqualTo("TEMPLATE_CATEGORY");

        // Rent increase letter with the data of the declared increase (decision 33).
        long increase = id(post(manager, "/api/v1/leases/" + lease + "/rent-increases", """
                {"kind": "COMPARATIVE_RENT", "newBaseRent": 760.00, "justification": "Mietspiegel 2026, Feld B3"}
                """));
        assertThat(post(manager, "/api/v1/leases/" + lease + "/rent-increases/" + increase + "/declare",
                "{\"receivedDate\": \"%s\", \"version\": 0}".formatted(today))).hasStatusOk();
        Map<String, Integer> comparative = template("RENT_INCREASE_COMPARATIVE");
        String text = String.join(" ", JsonPath.<List<String>>read(body(post(manager, "/api/v1/letters/preview",
                draft(comparative.get("id"), null, "{\"rentIncreaseId\": " + increase + "}"))),
                "$.paragraphs[*].spans[*].text"));
        assertThat(text).contains("700,00 €", "760,00 €", "60,00 €", "Mietspiegel 2026, Feld B3",
                LetterFacts.date(java.time.YearMonth.from(today).plusMonths(3).atDay(1)));

        // Serial letter: one per lease; the lease without email address gets its letter by post. Kim reads English:
        // the result counts the letters per language (requirement 217).
        long kimId = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "salutation": "NONE", "firstName": "Kim", "lastName": "Beispiel",
                 "correspondenceLanguage": "en"}
                """));
        lease("WE 02", today.minusYears(1), "500.00", kimId, null);
        Map<String, Integer> tenantLetter = template("TENANT_LETTER");
        MvcTestResult serial = post(accountant, "/api/v1/properties/" + propertyId + "/serial-letters", """
                {"templateId": %d, "subject": "Hausversammlung", "body": "{{recipient.salutation}}\\n\\nEinladung.",
                 "channel": "EMAIL"}
                """.formatted(tenantLetter.get("id")));
        assertThat(serial).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.letterIds").asArray().hasSize(2);
            json.assertThat().extractingPath("$.emailed").isEqualTo(1);
            json.assertThat().extractingPath("$.postLetterIds").asArray().hasSize(1);
            json.assertThat().extractingPath("$.german").isEqualTo(1);
            json.assertThat().extractingPath("$.english").isEqualTo(1);
        });
        int post = JsonPath.read(body(serial), "$.postLetterIds[0]");
        MvcTestResult pdf = get(accountant, "/api/v1/letters/pdf?ids=" + post);
        assertThat(pdf).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);
        assertThat(new String(pdf.getResponse().getContentAsByteArray(), 0, 4, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF");
        // Kim's letter by post is English (requirement 217, L38).
        GoldenText.assertMatches(DocumentType.LETTER, "en", pdf.getResponse().getContentAsByteArray(), golden());
        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/serial-letters", """
                {"templateId": %d, "subject": "x", "body": "x", "channel": "POST"}
                """.formatted(comparative.get("id")))).hasStatus(HttpStatus.CONFLICT);
    }

    // Helpers

    /** The values of the golden letters that change from run to run. */
    private Map<String, String> golden() {
        return GoldenText.values(Map.of("organization", organization),
                GoldenText.dates("today", LocalDate.now(java.time.ZoneId.of("Europe/Berlin"))));
    }

    private long lease(String unitName, LocalDate start, String baseRent, long tenantId, Long secondTenantId) {
        long unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": 60}
                """.formatted(unitName, building)));
        String parties = "{\"contactId\": %d, \"role\": \"TENANT\"}".formatted(tenantId)
                + (secondTenantId == null ? "" : ", {\"contactId\": %d, \"role\": \"TENANT\"}"
                        .formatted(secondTenantId));
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [%s],
                 "rentComponents": [{"type": "BASE_RENT", "amount": %s}], "activate": true}
                """.formatted(propertyId, unit, start, parties, baseRent)));
    }

    /** ID and version of a shipped template. */
    private Map<String, Integer> template(String code) {
        String json = body(get(manager, "/api/v1/letter-templates"));
        List<Map<String, Object>> found = JsonPath.read(json, "$[?(@.code == '" + code + "')]");
        Map<String, Object> template = found.getFirst();
        return Map.of("id", ((Number) template.get("id")).intValue(), "version",
                ((Number) template.get("version")).intValue());
    }

    /** A draft from the template's text; {@code body} replaces the "[Ihr Text]" line if given. */
    private String draft(Integer templateId, String text, String target) {
        String subject;
        String bodyText;
        if (templateId == null) {
            subject = "Betreff";
            bodyText = text;
        } else {
            String json = body(get(manager, "/api/v1/letter-templates/" + templateId));
            subject = JsonPath.read(json, "$.subject");
            bodyText = JsonPath.read(json, "$.body");
            if (text != null) {
                bodyText = bodyText.replace("[Ihr Text]", text)
                        .replace("**[Anlass, z. B. Ablesung der Zähler oder Wartung der Rauchwarnmelder]**", text);
            }
        }
        String targetFields = target.substring(1, target.length() - 1);
        return """
                {"templateId": %s, "subject": "%s", "body": "%s", %s}
                """.formatted(templateId, escape(subject), escape(bodyText), targetFields);
    }

    private String templateJson(String category, String text, Integer version) {
        return """
                {"name": "Eigene Vorlage", "category": "%s", "subject": "Betreff", "body": "%s", "version": %s}
                """.formatted(category, escape(text), version);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private static List<String> recipients(MimeMessage message) {
        try {
            return Arrays.stream(message.getAllRecipients()).map(Address::toString).toList();
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException(e);
        }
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

    private MvcTestResult delete(TestUser user, String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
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

    /** The text/plain part of a mail. */
    private static String plainText(Object content) throws Exception {
        if (content instanceof String text) {
            return text;
        }
        if (content instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                var part = multipart.getBodyPart(i);
                if (part.isMimeType("text/plain")) {
                    return (String) part.getContent();
                }
                if (part.getContent() instanceof MimeMultipart nested) {
                    String text = plainText(nested);
                    if (text != null) {
                        return text;
                    }
                }
            }
        }
        return null;
    }
}
