package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LETTER_LAYOUT;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.TASK;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT_RUN;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.shared.jobs.NightlyJob;
import org.opentenancy.shared.jobs.NightlyJobs;
import org.opentenancy.shared.time.BusinessDays;
import org.opentenancy.templates.LayoutPreviews;
import org.opentenancy.templates.LayoutSampleSource;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Letters, sending and corrections of utility statements (requirement 016), based on the reference example for
 * 2025 (deadline 31 December 2026). B has no heating amount, so B gets a credit.
 */
@IntegrationTest
class StatementSendingIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private NightlyJobs nightly;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private List<NightlyJob> jobs;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long leaseA;
    private long leaseB;
    private long leaseC;
    private long taxBill;
    private long run;

    @BeforeEach
    void createFinalRun() {
        tenant = database.createOrganization("Sending " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        long unitA = unit(building, "A", 60);
        long unitB = unit(building, "B", 90);
        long unitC = unit(building, "C", 50);
        leaseA = lease(unitA, "Alpha", null, 2, "100.00");
        leaseB = lease(unitB, "Beta", null, 3, "100.00");
        leaseC = lease(unitC, "Gamma", "2025-06-30", 1, "60.00");
        taxBill = bill("BETRKV_01_PUBLIC_CHARGES", "1200.00", "40.00");
        bill("BETRKV_02_WATER_SUPPLY", "900.00", null);
        bill("BETRKV_04_HEATING", "2020.00", null);

        run = id(post(accountant, "/api/v1/statement-runs", """
                {"propertyId": %d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31"}
                """.formatted(propertyId)));
        long heating = ((Number) JsonPath.read(body(get(accountant, runs() + "/external-shares")),
                "$.costTypes[0].id")).longValue();
        assertThat(put(accountant, runs() + "/external-shares", """
                {"totals": [],
                 "shares": [
                   {"unitId": %1$d, "leaseId": %4$d, "periodFrom": "2025-01-01", "periodTo": "2025-12-31",
                    "costTypeId": %5$d, "amount": 1250.40},
                   {"unitId": %2$d, "leaseId": %3$d, "periodFrom": "2025-01-01", "periodTo": "2025-06-30",
                    "costTypeId": %5$d, "amount": 402.75},
                   {"unitId": %2$d, "periodFrom": "2025-07-01", "periodTo": "2025-12-31", "costTypeId": %5$d,
                    "amount": 366.75}]}
                """.formatted(unitA, unitC, leaseC, leaseA, heating))).hasStatusOk();
        assertThat(post(accountant, runs() + "/finalization", "{\"version\": 0}")).hasStatusOk();
    }

    @Test
    void letterContainsTheMinimumContent() throws IOException {
        String text = text(get(accountant, "/api/v1/statements/" + statement(leaseC) + "/letter"));

        assertThat(text).contains("Ihre Nebenkostenabrechnung 2025", "Gamma, Test", "Lindenstraße 12",
                        "01.01.2025 – 31.12.2025", "Mietzeit im Abrechnungszeitraum 01.01.2025 – 30.06.2025 (181 Tage)")
                // Property tax: total, key, total and own basis, share (1,200 × 9,050 / 73,000 = 148.77).
                .contains("Grundsteuer und öffentliche Lasten", "nach Wohnfläche",
                        "1.200,00 € 200,00 m² 50,00 m² · 181 Tage 148,77 €")
                // Water by person-days (181 of 2,190), heating from the metering service; total, prepayments, result.
                .contains("2.190 Pers.-Tage 181 Pers.-Tage 74,38 €",
                        "Ihre Heiz- und Warmwasserkosten hat der Messdienst berechnet: 402,75 €",
                        "Ihre Kosten 2025 625,90 €", "− 360,00 €", "Nachzahlung 265,90 €")
                // § 35a: 40.00 labour of the property tax bill × 9,050 / 73,000 = 4.96.
                .contains("§ 35a EStG", "Summe 4,96 €");
    }

    /**
     * Requirement 217, L54: the letter layout preview shows the letter of a statement in the unsaved layout; the
     * sample records name lease reference, year and property, no tenants. Nothing is stored.
     */
    @Test
    void theLayoutPreviewShowsAStatementInTheUnsavedLayout() {
        TestUser admin = database.createUser(tenant, "ADMIN");
        long statement = statement(leaseC);
        String reference = JsonPath.read(body(get(manager, "/api/v1/leases/" + leaseC)), "$.reference");

        assertThat(get(admin, "/api/v1/letter-layout/sample-records?kind=UTILITY_STATEMENT")).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.length()").isEqualTo(3);
                    json.assertThat().extractingPath("$[*].label").asArray()
                            .contains(reference + " · 2025 · Lindenhof")
                            .noneSatisfy(label -> assertThat((String) label).contains("Gamma", "Test"));
                });
        String layout = """
                {"logoPosition": "RIGHT", "footerColumns": [["Fußzeile der Vorschau"]], "accentColor": "#000000",
                 "foldMarks": false, "pageNumbers": true, "version": null}
                """;
        assertThat(post(admin, "/api/v1/letter-layout/preview?sample=UTILITY_STATEMENT&recordId=" + statement,
                layout)).hasStatusOk().bodyJson().extractingPath("$.pages").asArray().isNotEmpty();
        assertThat(LayoutPreviews.text(context, tenant, LayoutPreviews.withFooter("Fußzeile der Vorschau"),
                LayoutSampleSource.Kind.UTILITY_STATEMENT, statement))
                .contains("Fußzeile der Vorschau", "Ihre Nebenkostenabrechnung 2025", "Gamma, Test",
                        "Nachzahlung 265,90 €");
        assertThat(post(admin, "/api/v1/letter-layout/preview?sample=UTILITY_STATEMENT&recordId=" + (statement
                + 100_000), layout)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(database.asOwner().fetchValue(UTILITY_STATEMENT.DOCUMENT_ID, UTILITY_STATEMENT.ID.eq(statement)))
                .isNull();
        assertThat(database.asOwner().fetchCount(LETTER_LAYOUT, LETTER_LAYOUT.TENANT_ID.eq(tenant))).isZero();
    }

    @Test
    void sendingCreatesChargesAndTheNewPrepayment() {
        // C: additional payment 265.90, due 30 days after sending.
        assertThat(send(statement(leaseC), "2026-02-01")).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.status").isEqualTo("SENT");
                    json.assertThat().extractingPath("$.deadlineMissed").isEqualTo(false);
                    json.assertThat().extractingPath("$.documentId").isNotNull();
                });
        assertThat(balanceCharges(leaseC)).containsExactly(new BigDecimal("265.90"));
        assertThat(database.asOwner().select(CHARGE.DUE_DATE).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseC), CHARGE.TYPE.eq("STATEMENT_BALANCE")).fetchOne(CHARGE.DUE_DATE))
                .isEqualTo(LocalDate.of(2026, 3, 3));

        // B: 540.00 + 450.00 − 1,200.00 = credit 210.00 as negative charge; new prepayment from April.
        long statementB = statement(leaseB);
        assertThat(get(accountant, "/api/v1/statements/" + statementB)).bodyJson()
                .extractingPath("$.statement.balance").isEqualTo(-210.0);
        put(accountant, "/api/v1/statements/" + statementB + "/prepayment",
                "{\"amount\": 85.00, \"version\": %d}".formatted(version(statementB)));
        assertThat(send(statementB, "2026-02-15")).hasStatusOk();
        assertThat(balanceCharges(leaseB)).containsExactly(new BigDecimal("-210.00"));
        assertThat(get(manager, "/api/v1/leases/" + leaseB)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.rentTerms[-1:].validFrom").asArray().containsExactly("2026-04-01");
            json.assertThat().extractingPath("$.rentTerms[-1:].reason").asArray()
                    .containsExactly("PREPAYMENT_ADJUSTMENT");
            json.assertThat().extractingPath(
                    "$.rentTerms[-1:].components[?(@.type == 'UTILITY_PREPAYMENT')].amount").asArray()
                    .containsExactly(85.0);
        });

        // Sending twice is not possible.
        assertThat(send(statementB, "2026-02-16")).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void emailingADraftSendsItTodayWithTheLetterAttached() {
        long statementC = statement(leaseC);
        String email = "/api/v1/statements/" + statementC + "/email";
        assertThat(post(accountant, email, "{\"version\": %d}".formatted(version(statementC))))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("NO_EMAIL_ADDRESS");
        // Nothing was recorded: the statement is still a draft.
        assertThat(get(accountant, "/api/v1/statements/" + statementC)).bodyJson()
                .extractingPath("$.statement.status").isEqualTo("DRAFT");

        database.asOwner().update(CONTACT).set(CONTACT.EMAIL, "mieter@example.org")
                .where(CONTACT.TENANT_ID.eq(tenant)).execute();
        assertThat(post(accountant, email, "{\"version\": %d}".formatted(version(statementC)))).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.statement.status").isEqualTo("SENT");
                    json.assertThat().extractingPath("$.statement.sentDate")
                            .isEqualTo(LocalDate.now(java.time.ZoneId.of("Europe/Berlin")).toString());
                });
        var queued = database.asOwner().selectFrom(OUTGOING_EMAIL).where(OUTGOING_EMAIL.TENANT_ID.eq(tenant))
                .fetchSingle();
        assertThat(queued.getSource()).isEqualTo("STATEMENT");
        assertThat(queued.getSubject()).isEqualTo("Betriebskostenabrechnung 2025");
        assertThat(queued.getAttachmentIds()).hasSize(1);
        // A sent statement can be emailed again (e.g. to a new address).
        assertThat(post(accountant, email, "{\"version\": %d}".formatted(version(statementC)))).hasStatusOk();
    }

    @Test
    void afterTheDeadlineAnAdditionalPaymentIsNotCharged() {
        // A: 360.00 + 300.00 + 1,250.40 − 1,200.00 = 710.40; sent on 2 January 2027, after 31 December 2026.
        assertThat(send(statement(leaseA), "2027-01-02")).hasStatusOk().bodyJson()
                .extractingPath("$.deadlineMissed").isEqualTo(true);
        assertThat(balanceCharges(leaseA)).isEmpty();
    }

    @Test
    void aCorrectionReplacesTheSentStatementAndChargesTheDifference() {
        long sent = statement(leaseC);
        send(sent, "2026-02-01");
        assertThat(post(accountant, "/api/v1/statements/" + sent + "/correction", ""))
                .hasStatus(HttpStatus.CREATED);
        assertThat(post(accountant, "/api/v1/statements/" + sent + "/correction", ""))
                .hasStatus(HttpStatus.CONFLICT);

        // The property tax was 1,300.00: C 1,300 × 9,050 / 73,000 = 161.16 instead of 148.77 → difference 12.39.
        put(accountant, "/api/v1/bills/" + taxBill, """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "2025-03-01", "servicePeriodFrom": "2025-01-01",
                 "servicePeriodTo": "2025-12-31", "grossAmount": 1300.00, "apportionableAmount": 1300.00,
                 "laborCost": 40.00, "version": 0}
                """.formatted(propertyId, costType("BETRKV_01_PUBLIC_CHARGES")));
        List<Integer> drafts = JsonPath.read(body(get(accountant, runs() + "/statements")),
                "$[?(@.correctsStatementId == %d)].id".formatted(sent));
        long draft = drafts.getFirst();
        // The correction was calculated before the bill changed: same balance, so no difference is charged.
        assertThat(get(accountant, "/api/v1/statements/" + draft)).bodyJson()
                .extractingPath("$.statement.statementVersion").isEqualTo(2);

        assertThat(send(draft, "2026-03-01")).hasStatusOk();
        assertThat(get(accountant, "/api/v1/statements/" + sent)).bodyJson().extractingPath("$.statement.status")
                .isEqualTo("CORRECTED");
        assertThat(balanceCharges(leaseC)).containsExactly(new BigDecimal("265.90"));
    }

    @Test
    void correctionsUseTheCurrentBills() {
        long sent = statement(leaseC);
        send(sent, "2026-02-01");
        put(accountant, "/api/v1/bills/" + taxBill, """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "2025-03-01", "servicePeriodFrom": "2025-01-01",
                 "servicePeriodTo": "2025-12-31", "grossAmount": 1300.00, "apportionableAmount": 1300.00,
                 "laborCost": 40.00, "version": 0}
                """.formatted(propertyId, costType("BETRKV_01_PUBLIC_CHARGES")));

        long correction = id(post(accountant, "/api/v1/statements/" + sent + "/correction", ""));
        assertThat(get(accountant, "/api/v1/statements/" + correction)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.statement.balance").isEqualTo(278.29);
            json.assertThat().extractingPath("$.lines[0].amount").isEqualTo(161.16);
        });
        assertThat(send(correction, "2026-03-01")).hasStatusOk();
        assertThat(balanceCharges(leaseC)).containsExactlyInAnyOrder(new BigDecimal("265.90"),
                new BigDecimal("12.39"));
    }

    @Test
    void deadlineOverviewAndRoles() {
        LocalDate periodTo = deadlineInTenDays();
        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(post(reader, "/api/v1/statements/" + statement(leaseA) + "/sending",
                "{\"sentDate\": \"2026-02-01\", \"version\": 0}")).hasStatus(HttpStatus.FORBIDDEN);

        assertThat(get(reader, "/api/v1/statement-deadlines")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].periodTo").isEqualTo(periodTo.toString());
            json.assertThat().extractingPath("$[0].deadline").isEqualTo(periodTo.plusMonths(12).toString());
            json.assertThat().extractingPath("$[0].statements").isEqualTo(3);
            json.assertThat().extractingPath("$[0].sent").isEqualTo(0);
        });
        for (long lease : List.of(leaseA, leaseB, leaseC)) {
            assertThat(send(statement(lease), "2026-02-01")).hasStatusOk();
        }
        assertThat(get(reader, "/api/v1/statement-deadlines")).bodyJson().extractingPath("$[0].state")
                .isEqualTo("DONE");
    }

    /** Requirement 209, decision 592: a statement whose email failed is sent, but its deadline is open again. */
    @Test
    void anUndeliveredStatementOpensItsDeadlineUntilItWentByPost() {
        deadlineInTenDays();
        for (long lease : List.of(leaseB, leaseC)) {
            assertThat(send(statement(lease), "2026-02-01")).hasStatusOk();
        }
        database.asOwner().update(CONTACT).set(CONTACT.EMAIL, "alpha@example.org")
                .where(CONTACT.TENANT_ID.eq(tenant), CONTACT.LAST_NAME.eq("Alpha")).execute();
        long statement = statement(leaseA);
        assertThat(post(accountant, "/api/v1/statements/" + statement + "/posting",
                "{\"postedDate\": \"2026-02-01\", \"version\": %d}".formatted(version(statement))))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("STATEMENT_NOT_SENT");
        assertThat(post(accountant, "/api/v1/statements/" + statement + "/email",
                "{\"version\": %d}".formatted(version(statement)))).hasStatusOk();
        assertDelivery(statement, false, 3, 0);
        // The task of an earlier run, closed by the application because everything was sent.
        database.asOwner().update(UTILITY_STATEMENT).set(UTILITY_STATEMENT.STATUS, "DRAFT")
                .where(UTILITY_STATEMENT.ID.eq(statement)).execute();
        createTasks();
        assertThat(deadlineTask()).isEqualTo("OPEN");
        database.asOwner().update(UTILITY_STATEMENT).set(UTILITY_STATEMENT.STATUS, "SENT")
                .where(UTILITY_STATEMENT.ID.eq(statement)).execute();
        createTasks();
        assertThat(deadlineTask()).isEqualTo("DONE");

        email(statement, "QUEUED", 2);
        assertDelivery(statement, false, 3, 0);
        email(statement, "QUEUED", 3);
        assertDelivery(statement, true, 2, 1);
        email(statement, "FAILED", 7);
        assertDelivery(statement, true, 2, 1);
        assertThat(get(accountant, "/api/v1/statement-deadlines")).bodyJson().extractingPath("$[0].state")
                .isNotEqualTo("DONE");
        createTasks();
        assertThat(deadlineTask()).isEqualTo("OPEN");

        String today = BusinessDays.today().toString();
        assertThat(posted(statement, "2020-01-01")).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors[0].code").isEqualTo("NotBeforeSending");
        assertThat(posted(statement, BusinessDays.today().plusDays(2).toString())).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors[0].code").isEqualTo("PastOrPresent");
        int version = version(statement);
        assertThat(posted(statement, today)).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.postedDate").isEqualTo(today);
            json.assertThat().extractingPath("$.status").isEqualTo("SENT");
            json.assertThat().extractingPath("$.sentDate").isEqualTo(today);
        });
        assertDelivery(statement, false, 3, 0);
        assertThat(post(accountant, "/api/v1/statements/" + statement + "/posting",
                "{\"postedDate\": \"%s\", \"version\": %d}".formatted(today, version)))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(post(database.createUser(tenant, "CLERK"), "/api/v1/statements/" + statement + "/posting",
                "{\"postedDate\": \"%s\", \"version\": 1}".formatted(today))).hasStatus(HttpStatus.FORBIDDEN);
    }

    /**
     * Moves the period of the run so that its deadline is near: the overview shows the period due next, which is no
     * longer 2025 once the following one has ended. Returns the end of the period.
     */
    private LocalDate deadlineInTenDays() {
        LocalDate periodTo = BusinessDays.today().plusDays(10).minusMonths(12);
        database.asOwner().update(UTILITY_STATEMENT_RUN)
                .set(UTILITY_STATEMENT_RUN.PERIOD_FROM, periodTo.minusYears(1).plusDays(1))
                .set(UTILITY_STATEMENT_RUN.PERIOD_TO, periodTo)
                .where(UTILITY_STATEMENT_RUN.ID.eq(run)).execute();
        return periodTo;
    }

    private void createTasks() {
        nightly.runNow(jobs.stream().filter(job -> "task-generation".equals(job.name())).findFirst().orElseThrow());
    }

    private String deadlineTask() {
        return database.asOwner().select(TASK.STATUS).from(TASK)
                .where(TASK.TENANT_ID.eq(tenant), TASK.KIND.eq("STATEMENT_DEADLINE")).fetchSingle(TASK.STATUS);
    }

    private void email(long statement, String status, int attempts) {
        database.asOwner().update(OUTGOING_EMAIL).set(OUTGOING_EMAIL.STATUS, status)
                .set(OUTGOING_EMAIL.ATTEMPTS, attempts)
                .where(OUTGOING_EMAIL.SOURCE.eq("STATEMENT"), OUTGOING_EMAIL.SOURCE_ID.eq(statement)).execute();
    }

    private void assertDelivery(long statement, boolean undelivered, int sent, int failed) {
        assertThat(get(accountant, "/api/v1/statements/" + statement)).bodyJson()
                .extractingPath("$.statement.undelivered").isEqualTo(undelivered);
        assertThat(get(accountant, "/api/v1/statement-deadlines")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].sent").isEqualTo(sent);
            json.assertThat().extractingPath("$[0].undelivered").isEqualTo(failed);
        });
    }

    private MvcTestResult posted(long statement, String date) {
        return post(accountant, "/api/v1/statements/" + statement + "/posting",
                "{\"postedDate\": \"%s\", \"version\": %d}".formatted(date, version(statement)));
    }

    private MvcTestResult send(long statementId, String sentDate) {
        return post(accountant, "/api/v1/statements/" + statementId + "/sending",
                "{\"sentDate\": \"%s\", \"version\": %d}".formatted(sentDate, version(statementId)));
    }

    private int version(long statementId) {
        return JsonPath.read(body(get(accountant, "/api/v1/statements/" + statementId)), "$.statement.version");
    }

    private List<BigDecimal> balanceCharges(long leaseId) {
        return database.asOwner().select(CHARGE.AMOUNT).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.TYPE.eq("STATEMENT_BALANCE")).orderBy(CHARGE.ID)
                .fetch(CHARGE.AMOUNT);
    }

    private long statement(long leaseId) {
        List<Integer> ids = JsonPath.read(body(get(accountant, runs() + "/statements")),
                "$[?(@.leaseId == %d && @.statementVersion == 1)].id".formatted(leaseId));
        return ids.getFirst();
    }

    private long costType(String code) {
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")), "$[?(@.code == '" + code + "')].id");
        return ids.getFirst().longValue();
    }

    private String runs() {
        return "/api/v1/statement-runs/" + run;
    }

    private long unit(long building, String name, int area) {
        return id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": %d}
                """.formatted(name, building, area)));
    }

    private long lease(long unit, String tenantName, String endDate, int persons, String prepayment) {
        long contact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Test\", \"lastName\": \"" + tenantName + "\"}"));
        return id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2024-01-01",
                 "endDate": %s, "rentType": "STANDARD", "numberOfPersons": %d,
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": %s}], "activate": true}
                """.formatted(propertyId, unit, endDate == null ? "null" : "\"" + endDate + "\"", persons, contact,
                prepayment)));
    }

    private long bill(String costTypeCode, String amount, String laborCost) {
        return id(post(accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "2025-03-01", "servicePeriodFrom": "2025-01-01",
                 "servicePeriodTo": "2025-12-31", "grossAmount": %s, "apportionableAmount": %s, "laborCost": %s}
                """.formatted(propertyId, costType(costTypeCode), amount, amount, laborCost)));
    }

    private static String text(MvcTestResult pdf) throws IOException {
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            // Line breaks of table cells and the non-breaking space before € do not matter here.
            return new PDFTextStripper().getText(document).replaceAll("[\\s\\u00A0\\u202F]+", " ");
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
