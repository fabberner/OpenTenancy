package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.DUNNING_NOTICE;
import static org.opentenancy.jooq.Tables.LETTER_LAYOUT;
import static org.opentenancy.jooq.Tables.NOTIFICATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.jobs.NightlyJobs;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.opentenancy.templates.LayoutPreviews;
import org.opentenancy.templates.LayoutSampleSource;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Open items, dunning proposals, approval with letter and cancellation via the REST API (requirement 009). */
@IntegrationTest
class DunningIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final LocalDate start = YearMonth.from(today).minusMonths(3).atDay(1);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private DunningJob job;

    @Autowired
    private NightlyJobs nightly;

    @Autowired
    private ApplicationContext context;

    private long tenant;
    private String organization;
    private TestUser accountant;
    private long leaseId;
    private long contactId;

    @BeforeEach
    void createLeaseInArrears() {
        organization = "Dunning " + UUID.randomUUID();
        tenant = database.createOrganization(organization);
        TestUser manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        long propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        long unit = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 70}
                """.formatted(building)));
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Jonas\", \"lastName\": \"Schulz\"}"));
        contactId = contact;
        // Three past months unpaid: 3 × 950.00 overdue (the current month may not be due yet).
        leaseId = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 750.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 200.00}], "activate": true}
                """.formatted(propertyId, unit, start, contact)));
        id(post(accountant, "/api/v1/bank-accounts", "{\"name\": \"Mietkonto\", \"iban\": \"DE02120300000000202051\"}"));
        assertThat(put(accountant, "/api/v1/dunning-settings", """
                {"minimumAmount": 10.00, "graceDays": 5, "version": -1, "levels": [
                 {"level": 1, "name": "Zahlungserinnerung", "fee": 0.00, "deadlineDays": 14},
                 {"level": 2, "name": "1. Mahnung", "fee": 2.50, "deadlineDays": 10},
                 {"level": 3, "name": "Letzte Mahnung", "fee": 5.00, "deadlineDays": 7}]}
                """)).hasStatusOk().bodyJson().extractingPath("$.version").isEqualTo(0);
    }

    @Test
    void openItemsShowTheArrearsWithTheTerminationHint() {
        assertThat(get(accountant, "/api/v1/open-items")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[?(@.leaseId == %d)].tenantNames[0]".formatted(leaseId)).asArray()
                    .containsExactly("Schulz, Jonas");
            // At least the three past months: more than two monthly rents over more than two due dates.
            json.assertThat().extractingPath("$.items[?(@.leaseId == %d)].terminationHint".formatted(leaseId)).asArray()
                    .containsExactly(true);
            json.assertThat().extractingPath("$.items[?(@.leaseId == %d)].lastLevel".formatted(leaseId)).asArray()
                    .containsExactly(0);
            // Requirement 066: the oldest charge is about three months old.
            json.assertThat().extractingPath("$.items[?(@.leaseId == %d)].ageBand".formatted(leaseId)).asArray()
                    .containsAnyOf("DAYS_61_TO_90", "OVER_90");
        });
    }

    /**
     * Requirement 214, L8, hand-calculated: Lindenhof with two leases missing 450.00 (100 days) and 1,210.50 (40
     * days) → 1,660.50; Gartenstraße with one lease missing 95.00 (10 days); total 1,755.50. Filters, sorting and
     * paging follow; the totals follow the filters, the export contains the same rows.
     */
    @Test
    void openItemsAreFilteredSortedPagedAndTotalledPerProperty() {
        long org = database.createOrganization("Open items " + UUID.randomUUID());
        TestUser manager = database.createUser(org, "MANAGER");
        TestUser user = database.createUser(org, "ACCOUNTANT");
        long linden = property(manager, "Lindenhof");
        long garten = property(manager, "Gartenstraße");
        long old = leaseWithCharge(manager, org, linden, "450.00", 100);
        long middle = leaseWithCharge(manager, org, linden, "1210.50", 40);
        long recent = leaseWithCharge(manager, org, garten, "95.00", 10);

        assertThat(get(user, "/api/v1/open-items")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(3);
            json.assertThat().extractingPath("$.items[*].leaseId").asArray()
                    .containsExactly((int) middle, (int) old, (int) recent);
            json.assertThat().extractingPath("$.items[0].propertyId").isEqualTo((int) linden);
        });
        assertThat(get(user, "/api/v1/open-items?sort=totalOverdue")).bodyJson().extractingPath("$.items[*].leaseId")
                .asArray().containsExactly((int) recent, (int) old, (int) middle);
        assertThat(get(user, "/api/v1/open-items?sort=daysOverdue,desc")).bodyJson()
                .extractingPath("$.items[*].leaseId").asArray().containsExactly((int) old, (int) middle, (int) recent);
        assertThat(get(user, "/api/v1/open-items?sort=daysOverdue")).bodyJson()
                .extractingPath("$.items[*].leaseId").asArray().containsExactly((int) recent, (int) middle, (int) old);
        assertThat(get(user, "/api/v1/open-items?sort=tenantNames")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(user, "/api/v1/open-items?size=2&page=1")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(3);
            json.assertThat().extractingPath("$.items[*].leaseId").asArray().containsExactly((int) recent);
        });
        assertThat(get(user, "/api/v1/open-items?propertyId=" + linden)).bodyJson()
                .extractingPath("$.items[*].leaseId").asArray().containsExactly((int) middle, (int) old);
        assertThat(get(user, "/api/v1/open-items?ageBand=OVER_90")).bodyJson()
                .extractingPath("$.items[*].leaseId").asArray().containsExactly((int) old);

        assertThat(get(user, "/api/v1/open-items/totals")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.properties[*].propertyName").asArray()
                    .containsExactly("Gartenstraße", "Lindenhof");
            json.assertThat().extractingPath("$.properties[1].leases").isEqualTo(2);
            json.assertThat().extractingPath("$.properties[1].totalOverdue").isEqualTo(1660.5);
            json.assertThat().extractingPath("$.properties[0].totalOverdue").isEqualTo(95.0);
            json.assertThat().extractingPath("$.leases").isEqualTo(3);
            json.assertThat().extractingPath("$.totalOverdue").isEqualTo(1755.5);
        });

        // A level-1 notice for the lease missing 1,210.50: "Level 1" leaves only it, the totals follow.
        assertThat(put(user, "/api/v1/dunning-settings", """
                {"minimumAmount": 10.00, "graceDays": 0, "version": -1, "levels": [
                 {"level": 1, "name": "Zahlungserinnerung", "fee": 0.00, "deadlineDays": 14},
                 {"level": 2, "name": "1. Mahnung", "fee": 2.50, "deadlineDays": 10},
                 {"level": 3, "name": "Letzte Mahnung", "fee": 5.00, "deadlineDays": 7}]}
                """)).hasStatusOk();
        nightly.runNow(job);
        List<Number> drafts = JsonPath.read(body(get(user,
                "/api/v1/dunning-notices?status=DRAFT&leaseId=" + middle)), "$.items[*].id");
        assertThat(post(user, "/api/v1/dunning-notices/" + drafts.getFirst() + "/approve", "{\"version\": 0}"))
                .hasStatusOk();
        assertThat(get(user, "/api/v1/open-items?level=1")).bodyJson()
                .extractingPath("$.items[*].leaseId").asArray().containsExactly((int) middle);
        assertThat(get(user, "/api/v1/open-items?level=0")).bodyJson()
                .extractingPath("$.items[*].leaseId").asArray().containsExactly((int) old, (int) recent);
        assertThat(get(user, "/api/v1/open-items/totals?level=1")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.properties[*].propertyName").asArray().containsExactly("Lindenhof");
            json.assertThat().extractingPath("$.properties[0].leases").isEqualTo(1);
            json.assertThat().extractingPath("$.totalOverdue").isEqualTo(1210.5);
        });

        // The export has the rows of the filtered and sorted list.
        MvcTestResult export = get(user,
                "/api/v1/open-items/export?format=CSV&language=en&propertyId=" + linden + "&sort=totalOverdue");
        assertThat(export).hasStatusOk();
        String csv = new String(export.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).doesNotContain("Gartenstraße").contains("Lindenhof");
        // The fifth column holds the missing amount; the rows follow the sort by it.
        assertThat(csv.lines().skip(1).map(line -> line.split(";", -1)[4]).toList())
                .containsExactly("450.00", "1210.50");
    }

    private long property(TestUser manager, String name) {
        return id(post(manager, "/api/v1/properties", """
                {"name": "%s", "address": {"street": "%s", "houseNumber": "1", "zipCode": "10969", "city": "Berlin"}}
                """.formatted(name, name)));
    }

    /** A lease starting next month (no generated charges) with one overdue charge due the given days ago. */
    private long leaseWithCharge(TestUser manager, long org, long property, String amount, int daysAgo) {
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + property)),
                "$.buildings[0].id")).longValue();
        long unit = id(post(manager, "/api/v1/properties/" + property + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": 50}
                """.formatted(UUID.randomUUID().toString().substring(0, 8), building)));
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alpha\"}"));
        long lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00}], "activate": true}
                """.formatted(property, unit, YearMonth.from(today).plusMonths(1).atDay(1), contact)));
        LocalDate due = today.minusDays(daysAgo);
        database.asOwner().insertInto(CHARGE).set(CHARGE.TENANT_ID, org).set(CHARGE.LEASE_ID, lease)
                .set(CHARGE.TYPE, "OTHER").set(CHARGE.ORIGIN, "MANUAL").set(CHARGE.PERIOD_FROM, due)
                .set(CHARGE.PERIOD_TO, due).set(CHARGE.AMOUNT, new BigDecimal(amount)).set(CHARGE.DUE_DATE, due)
                .set(CHARGE.DESCRIPTION, "Schlüssel").execute();
        return lease;
    }

    @Test
    void rentCountsAsMissingOnlyAfterTheDaysOfTheOrganization() {
        // Requirement 066, decision 221: with 15 days, charges due in the last 15 days are not missing yet.
        assertThat(get(accountant, "/api/v1/dunning-settings")).bodyJson().extractingPath("$.rentMissingAfterDays")
                .isEqualTo(3);
        assertThat(put(accountant, "/api/v1/dunning-settings", """
                {"minimumAmount": 10.00, "graceDays": 5, "rentMissingAfterDays": 15, "version": 0, "levels": [
                 {"level": 1, "name": "Zahlungserinnerung", "fee": 0.00, "deadlineDays": 14},
                 {"level": 2, "name": "1. Mahnung", "fee": 2.50, "deadlineDays": 10},
                 {"level": 3, "name": "Letzte Mahnung", "fee": 5.00, "deadlineDays": 7}]}
                """)).hasStatusOk().bodyJson().extractingPath("$.rentMissingAfterDays").isEqualTo(15);
        java.math.BigDecimal expected = database.asOwner().select(org.jooq.impl.DSL.sum(
                        org.opentenancy.jooq.Tables.CHARGE.AMOUNT))
                .from(org.opentenancy.jooq.Tables.CHARGE)
                .where(org.opentenancy.jooq.Tables.CHARGE.LEASE_ID.eq(leaseId),
                        org.opentenancy.jooq.Tables.CHARGE.DUE_DATE.lt(today.minusDays(15)))
                .fetchSingle().value1();

        assertThat(get(accountant, "/api/v1/open-items")).bodyJson()
                .extractingPath("$.items[?(@.leaseId == %d)].totalOverdue".formatted(leaseId)).asArray()
                .containsExactly(expected.doubleValue());
    }

    @Test
    void proposalApprovalLetterNextLevelAndCancellation() throws IOException {
        keepThreeMonthsOfCharges();
        nightly.runNow(job);
        long draft = noticeId("DRAFT");
        // Requirement 144: the arrears of the property reach those who work on accounting, once a day.
        assertThat(database.asOwner().fetchCount(NOTIFICATION, NOTIFICATION.TENANT_ID.eq(tenant),
                NOTIFICATION.KIND.eq("RENT_ARREARS"))).isPositive();
        assertThat(get(accountant, "/api/v1/dunning-notices/" + draft + "/items")).bodyJson()
                .extractingPath("$.length()").asNumber()
                .satisfies(n -> assertThat(n.intValue()).isGreaterThanOrEqualTo(6));

        MvcTestResult approved = post(accountant, "/api/v1/dunning-notices/" + draft + "/approve", "{\"version\": 0}");
        assertThat(approved).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
            json.assertThat().extractingPath("$.level").isEqualTo(1);
            json.assertThat().extractingPath("$.deadline").isEqualTo(today.plusDays(14).toString());
        });
        long document = ((Number) JsonPath.read(body(approved), "$.documentId")).longValue();
        assertThat(database.asOwner().select(DOCUMENT.LEASE_ID, DOCUMENT.CATEGORY).from(DOCUMENT)
                .where(DOCUMENT.ID.eq(document)).fetchSingle().value2()).isEqualTo("LETTER");
        String letter = text(get(accountant, "/api/v1/documents/" + document + "/content"));
        assertThat(letter).contains("Zahlungserinnerung", "Schulz, Jonas", "Nettokaltmiete", "750,00",
                "DE02 1203 0000 0000 2020 51", "Lindenstraße 12");
        GoldenText.assertMatches(DocumentType.DUNNING_LETTER, "de", letter, golden(Locale.GERMANY));
        assertThat(text(get(accountant, "/api/v1/dunning-notices/letters?ids=" + draft)))
                .contains("Zahlungserinnerung");

        // The deadline has not expired: no new proposal. After it, level 2 with its fee.
        nightly.runNow(job);
        assertThat(get(accountant, "/api/v1/dunning-notices?status=DRAFT&leaseId=" + leaseId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        database.asOwner().update(DUNNING_NOTICE).set(DUNNING_NOTICE.DEADLINE, today.minusDays(1))
                .where(DUNNING_NOTICE.ID.eq(draft)).execute();
        nightly.runNow(job);
        long second = noticeId("DRAFT");
        MvcTestResult secondApproved = post(accountant, "/api/v1/dunning-notices/" + second + "/approve",
                "{\"version\": 0}");
        assertThat(secondApproved).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.level").isEqualTo(2);
            json.assertThat().extractingPath("$.fee").isEqualTo(2.5);
        });
        assertThat(fees()).isEqualByComparingTo("2.50");

        // List filters (requirement 043): level, tenant name, notice date.
        String approvedList = "/api/v1/dunning-notices?status=APPROVED&leaseId=" + leaseId;
        assertThat(get(accountant, approvedList + "&level=2&sort=level,desc")).bodyJson()
                .extractingPath("$.items[*].id").asArray().containsExactly((int) second);
        assertThat(get(accountant, approvedList + "&q=schulz")).bodyJson()
                .extractingPath("$.items[*].id").asArray().contains((int) second);
        assertThat(get(accountant, approvedList + "&q=Niemand")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(accountant, approvedList + "&from=" + today.plusDays(1))).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);

        // Cancelling reverses the fee.
        int version = ((Number) JsonPath.read(body(secondApproved), "$.version")).intValue();
        assertThat(post(accountant, "/api/v1/dunning-notices/" + second + "/cancel",
                "{\"version\": %d}".formatted(version))).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("CANCELLED");
        assertThat(fees()).isEqualByComparingTo("0.00");
    }

    /** Requirement 057: the letter of a tenant with English correspondence language is English. */
    @Test
    void theLetterOfAnEnglishTenantIsEnglish() throws IOException {
        database.asOwner().execute("UPDATE contact SET correspondence_language = 'en' WHERE id = ?", contactId);
        keepThreeMonthsOfCharges();
        nightly.runNow(job);
        long draft = noticeId("DRAFT");
        MvcTestResult approved = post(accountant, "/api/v1/dunning-notices/" + draft + "/approve", "{\"version\": 0}");
        assertThat(approved).bodyJson().extractingPath("$.letterLanguage").isEqualTo("en");
        long document = ((Number) JsonPath.read(body(approved), "$.documentId")).longValue();

        String letter = text(get(accountant, "/api/v1/documents/" + document + "/content"));

        String deadline = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.UK)
                .format(today.plusDays(14));
        assertThat(letter).contains("Dear Sir or Madam,", "Base rent", "€750.00", "Please transfer the amount by",
                deadline, "Kind regards").doesNotContain("Nettokaltmiete", "750,00");
        GoldenText.assertMatches(DocumentType.DUNNING_LETTER, "en", letter, golden(Locale.UK));
    }

    /**
     * Requirement 217, L41: a broken dunning template refuses the approval before anything is created; the letter is
     * written before the fee, so no fee is left without a letter.
     */
    @Test
    void aBrokenDunningTemplateRefusesTheApprovalWithoutFeeOrLetter() {
        assertThat(put(accountant, "/api/v1/dunning-settings", """
                {"minimumAmount": 10.00, "graceDays": 5, "version": 0, "levels": [
                 {"level": 1, "name": "Zahlungserinnerung", "fee": 1.50, "deadlineDays": 14},
                 {"level": 2, "name": "1. Mahnung", "fee": 2.50, "deadlineDays": 10},
                 {"level": 3, "name": "Letzte Mahnung", "fee": 5.00, "deadlineDays": 7}]}
                """)).hasStatusOk();
        TestUser admin = database.createUser(tenant, "ADMIN");
        String template = "/api/v1/document-templates/DUNNING_LETTER/de";
        String shipped = JsonPath.read(body(get(admin, template)), "$.body");
        assertThat(put(admin, template, "{\"body\": %s, \"version\": null}".formatted(quote(shipped))))
                .hasStatusOk();
        // An update renamed a variable the copy uses.
        String broken = "UPDATE document_template SET body = replace(body, ?, ?) WHERE tenant_id = ?";
        database.asOwner().execute(broken, "${deadline}", "${frist}", tenant);
        nightly.runNow(job);
        long draft = noticeId("DRAFT");
        int documents = database.asOwner().fetchCount(DOCUMENT, DOCUMENT.TENANT_ID.eq(tenant));

        assertThat(post(accountant, "/api/v1/dunning-notices/" + draft + "/approve", "{\"version\": 0}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("TEMPLATE_BROKEN");
                    json.assertThat().extractingPath("$.template").isEqualTo("DUNNING_LETTER");
                    json.assertThat().extractingPath("$.language").isEqualTo("de");
                });
        assertThat(fees()).isEqualByComparingTo("0.00");
        assertThat(database.asOwner().fetchCount(DOCUMENT, DOCUMENT.TENANT_ID.eq(tenant))).isEqualTo(documents);
        assertThat(noticeId("DRAFT")).isEqualTo(draft);

        // Fixed: the approval creates letter and fee, and names the language of the letter. The draft is unchanged.
        database.asOwner().execute(broken, "${frist}", "${deadline}", tenant);
        assertThat(post(accountant, "/api/v1/dunning-notices/" + draft + "/approve", "{\"version\": 0}"))
                .hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("APPROVED");
                    json.assertThat().extractingPath("$.letterLanguage").isEqualTo("de");
                });
        assertThat(fees()).isEqualByComparingTo("1.50");
        assertThat(database.asOwner().fetchCount(DOCUMENT, DOCUMENT.TENANT_ID.eq(tenant))).isEqualTo(documents + 1);
    }

    @Test
    void approvedNoticesAreEmailedToTenantsWithAnAddress() {
        nightly.runNow(job);
        long draft = noticeId("DRAFT");
        assertThat(post(accountant, "/api/v1/dunning-notices/" + draft + "/email", "{}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("DUNNING_NOT_APPROVED");
        assertThat(post(accountant, "/api/v1/dunning-notices/" + draft + "/approve", "{\"version\": 0}"))
                .hasStatusOk();
        // Without any tenant email address the letter has to go by post.
        assertThat(post(accountant, "/api/v1/dunning-notices/" + draft + "/email", "{}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("NO_EMAIL_ADDRESS");

        database.asOwner().update(CONTACT).set(CONTACT.EMAIL, "jonas@example.org")
                .where(CONTACT.TENANT_ID.eq(tenant)).execute();
        assertThat(post(accountant, "/api/v1/dunning-notices/" + draft + "/email", "{}")).hasStatusOk().bodyJson()
                .extractingPath("$.withoutEmail").asArray().isEmpty();
        var email = database.asOwner().selectFrom(OUTGOING_EMAIL).where(OUTGOING_EMAIL.TENANT_ID.eq(tenant))
                .fetchSingle();
        assertThat(email.getSource()).isEqualTo("DUNNING_NOTICE");
        assertThat(email.getSubject()).isEqualTo("Zahlungserinnerung");
        assertThat(email.getText()).startsWith("Guten Tag Jonas Schulz,").contains("„Zahlungserinnerung“");
        assertThat(email.getAttachmentIds()).hasSize(1);
    }

    @Test
    void aLeasePaidOffBeforeApprovalGetsNoNotice() {
        nightly.runNow(job);
        long draft = noticeId("DRAFT");
        assertThat(post(accountant, "/api/v1/leases/" + leaseId + "/payments",
                "{\"bookingDate\": \"%s\", \"amount\": 5000.00}".formatted(today))).hasStatus(HttpStatus.CREATED);

        assertThat(post(accountant, "/api/v1/dunning-notices/" + draft + "/approve", "{\"version\": 0}"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("NOTHING_OVERDUE");
        assertThat(get(accountant, "/api/v1/dunning-notices?leaseId=" + leaseId)).bodyJson()
                .extractingPath("$.items[0].status").isEqualTo("DISCARDED");
    }

    @Test
    void readersCannotApproveAndOtherOrganizationsSeeNothing() {
        nightly.runNow(job);
        long draft = noticeId("DRAFT");
        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");

        assertThat(post(reader, "/api/v1/dunning-notices/" + draft + "/approve", "{\"version\": 0}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(reader, "/api/v1/open-items")).hasStatusOk();
        assertThat(get(stranger, "/api/v1/dunning-notices")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(post(stranger, "/api/v1/dunning-notices/" + draft + "/discard", "{\"version\": 0}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(accountant, "/api/v1/dunning-notices/" + draft + "/discard", "{\"version\": 0}"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("DISCARDED");
    }

    /**
     * Requirement 217, L54: the letter layout preview shows an approved dunning letter in the unsaved layout, in the
     * recipient's language; nothing is stored. Only administrators; other notices give 404.
     */
    @Test
    void theLayoutPreviewShowsAnApprovedDunningLetterInTheUnsavedLayout() {
        nightly.runNow(job);
        long notice = noticeId("DRAFT");
        assertThat(post(accountant, "/api/v1/dunning-notices/" + notice + "/approve", "{\"version\": 0}"))
                .hasStatusOk();
        TestUser admin = database.createUser(tenant, "ADMIN");
        TestUser clerk = database.createUser(tenant, "CLERK");
        int documents = database.asOwner().fetchCount(DOCUMENT, DOCUMENT.TENANT_ID.eq(tenant));
        String reference = JsonPath.read(body(get(accountant, "/api/v1/leases/" + leaseId)), "$.reference");

        assertThat(get(admin, "/api/v1/letter-layout/sample-records?kind=DUNNING_LETTER")).hasStatusOk().bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$[*].id").asArray().containsExactly((int) notice);
                    json.assertThat().extractingPath("$[0].label").asString()
                            .startsWith(reference + " · Zahlungserinnerung · ").doesNotContain("Schulz", "Jonas");
                });
        String layout = """
                {"logoPosition": "RIGHT", "footerColumns": [["Fußzeile der Vorschau"]], "accentColor": "#000000",
                 "foldMarks": false, "pageNumbers": true, "version": null}
                """;
        String preview = "/api/v1/letter-layout/preview?sample=DUNNING_LETTER&recordId=";
        assertThat(post(admin, preview + notice, layout)).hasStatusOk().bodyJson().extractingPath("$.pages")
                .asArray().isNotEmpty();
        assertThat(LayoutPreviews.text(context, tenant, LayoutPreviews.withFooter("Fußzeile der Vorschau"),
                LayoutSampleSource.Kind.DUNNING_LETTER, notice))
                .contains("Fußzeile der Vorschau", "Zahlungserinnerung", "Schulz, Jonas", "750,00");

        assertThat(post(clerk, preview + notice, layout)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(clerk, "/api/v1/letter-layout/sample-records?kind=DUNNING_LETTER"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(admin, preview + (notice + 100_000), layout)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(admin, "/api/v1/letter-layout/preview?sample=DUNNING_LETTER", layout))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(database.asOwner().fetchCount(DOCUMENT, DOCUMENT.TENANT_ID.eq(tenant))).isEqualTo(documents);
        assertThat(database.asOwner().fetchCount(LETTER_LAYOUT, LETTER_LAYOUT.TENANT_ID.eq(tenant))).isZero();
    }

    /**
     * The charges of the first three months only, moved to January to March 2025, so the golden letter has the same
     * rows on any day (requirement 217, L38). The prepayment falls due a day after the base rent, so the rows keep
     * their order whichever charge was created first.
     */
    private void keepThreeMonthsOfCharges() {
        database.asOwner().deleteFrom(CHARGE).where(CHARGE.LEASE_ID.eq(leaseId),
                CHARGE.DUE_DATE.ge(start.plusMonths(3))).execute();
        for (int month = 0; month < 3; month++) {
            LocalDate from = LocalDate.of(2025, month + 1, 1);
            database.asOwner().update(CHARGE).set(CHARGE.PERIOD_FROM, from)
                    .set(CHARGE.PERIOD_TO, from.withDayOfMonth(from.lengthOfMonth()))
                    .set(CHARGE.DUE_DATE, DSL.when(CHARGE.RENT_COMPONENT_TYPE.eq("BASE_RENT"), from.withDayOfMonth(3))
                            .otherwise(from.withDayOfMonth(4)))
                    .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.PERIOD_FROM.eq(start.plusMonths(month))).execute();
        }
    }

    /** The values of the golden dunning letter that change from day to day (requirement 217, L38). */
    private Map<String, String> golden(Locale locale) {
        boolean german = locale.getLanguage().equals("de");
        DateTimeFormatter date = DateTimeFormatter.ofPattern(german ? "dd.MM.yyyy" : "d MMMM yyyy", locale);
        Map<String, String> values = new LinkedHashMap<>();
        values.put("organization", organization);
        values.put("reference", JsonPath.read(body(get(accountant, "/api/v1/leases/" + leaseId)), "$.reference"));
        values.put("today", date.format(today));
        values.put("deadline", date.format(today.plusDays(14)));
        return values;
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
                .replace("\t", "\\t") + "\"";
    }

    private long noticeId(String status) {
        List<Number> ids = JsonPath.read(body(get(accountant,
                "/api/v1/dunning-notices?status=" + status + "&leaseId=" + leaseId)), "$.items[*].id");
        assertThat(ids).hasSize(1);
        return ids.getFirst().longValue();
    }

    private BigDecimal fees() {
        return database.asOwner().select(DSL.coalesce(DSL.sum(CHARGE.AMOUNT),
                        BigDecimal.ZERO)).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.TYPE.eq("DUNNING_FEE")).fetchSingle().value1();
    }

    private static String text(MvcTestResult pdf) throws IOException {
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            return new PDFTextStripper().getText(document);
        }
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
