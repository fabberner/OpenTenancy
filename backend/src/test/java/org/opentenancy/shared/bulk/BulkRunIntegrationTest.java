package org.opentenancy.shared.bulk;

import static org.opentenancy.jooq.Tables.BULK_RUN;
import static org.opentenancy.jooq.Tables.RENT_TERM;
import static org.opentenancy.jooq.Tables.TASK;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opentenancy.shared.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Bulk runs (requirement 026): preview, background execution with the same results as the single actions, skips,
 * failures and retry, stop, task on completion, permissions, isolation and performance.
 */
@IntegrationTest
class BulkRunIntegrationTest {

    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final YearMonth thisMonth = YearMonth.from(today);
    private final LocalDate leaseStart = thisMonth.minusYears(2).atDay(1);
    private final LocalDate indexMonth = thisMonth.minusMonths(2).atDay(1);
    /** Index 117.4 at the start, 121.8 now: 800.00 × 121.8 ÷ 117.4 = 829.98. */
    private final String indexBase = """
            , "indexBaseMonth": "%s", "indexBaseValue": 117.4""".formatted(leaseStart);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private BulkRunner runner;

    @Autowired
    private BulkRunService service;

    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long building;
    private long contact;

    @BeforeEach
    void organization() {
        tenant = database.createOrganization("Bulk " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(send(HttpMethod.POST, manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        contact = id(send(HttpMethod.POST, manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alt\"}"));
        assertThat(send(HttpMethod.PUT, manager, "/api/v1/price-index",
                "{\"month\": \"%s\", \"value\": 121.8}".formatted(indexMonth))).hasStatusOk();
    }

    @Test
    void indexIncreasesFromPreviewToEffectiveRentTerms() {
        long indexLease = lease("INDEX", "800.00", indexBase);
        long standardLease = lease("STANDARD", "700.00", "");

        long run = preview(manager, "INDEX_INCREASES", "{}", List.of(indexLease, standardLease));
        assertThat(items(run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("PENDING");
            json.assertThat().extractingPath("$.items[0].label").asString().startsWith("M-").contains("Lindenhof");
            json.assertThat().extractingPath("$.items[0].details.currentBaseRent").isEqualTo("800.00");
            json.assertThat().extractingPath("$.items[0].details.newBaseRent").isEqualTo("829.98");
            json.assertThat().extractingPath("$.items[1].status").isEqualTo("SKIPPED");
            json.assertThat().extractingPath("$.items[1].resultCode").isEqualTo("RentTypeMismatch");
        });
        // Nothing is saved by the preview.
        assertThat(get(manager, "/api/v1/leases/" + indexLease + "/rent-increases")).bodyJson()
                .extractingPath("$").asArray().isEmpty();

        startAndProcess(manager, run);

        assertThat(get(manager, "/api/v1/bulk-runs/" + run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.startedBy").isEqualTo((int) manager.userId());
            json.assertThat().extractingPath("$.counts.done").isEqualTo(1);
            json.assertThat().extractingPath("$.counts.skipped").isEqualTo(1);
        });
        long increase = ((Number) JsonPath.read(body(items(run)), "$.items[0].resultId")).longValue();
        assertThat(get(manager, "/api/v1/leases/" + indexLease + "/rent-increases")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].id").isEqualTo((int) increase);
            json.assertThat().extractingPath("$[0].status").isEqualTo("DRAFT");
            json.assertThat().extractingPath("$[0].newBaseRent").isEqualTo(829.98);
        });
        assertThat(database.asOwner().select(TASK.SUBJECT, TASK.ASSIGNEE_ID).from(TASK)
                .where(TASK.TENANT_ID.eq(tenant), TASK.KIND.eq("BULK_RUN_FINISHED")).fetch()
                .map(r -> r.value1() + " @" + r.value2())).containsExactly("1 / 1 / 0 @" + manager.userId());

        // Starting it again skips the lease, which has an open increase now.
        long again = preview(manager, "INDEX_INCREASES", "{}", List.of(indexLease));
        assertThat(items(again)).bodyJson().extractingPath("$.items[0].resultCode").isEqualTo("RENT_INCREASE_OPEN");

        // Letters by post as one PDF for printing.
        long letters = preview(manager, "INCREASE_LETTERS", "{\"channel\": \"POST\"}", List.of(increase));
        startAndProcess(manager, letters);
        assertThat(get(manager, "/api/v1/bulk-runs/" + letters)).bodyJson().extractingPath("$.counts.done")
                .isEqualTo(1);
        MvcTestResult pdf = get(manager, "/api/v1/bulk-runs/" + letters + "/document");
        assertThat(pdf).hasStatusOk().hasContentType(MediaType.APPLICATION_PDF);

        // Receipt today: the index rent takes effect from the month after next.
        LocalDate effective = thisMonth.plusMonths(2).atDay(1);
        long receipt = preview(manager, "RECORD_INCREASE_RECEIPT", "{\"receivedDate\": \"%s\"}".formatted(today),
                List.of(increase));
        assertThat(items(receipt)).bodyJson().extractingPath("$.items[0].details.effectiveDate")
                .isEqualTo(effective.toString());
        startAndProcess(manager, receipt);
        assertThat(get(manager, "/api/v1/leases/" + indexLease)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.rentTerms[1].reason").isEqualTo("INDEX");
            json.assertThat().extractingPath("$.rentTerms[1].validFrom").isEqualTo(effective.toString());
        });
    }

    @Test
    void comparativeIncreasesForAPropertyAreCapped() {
        // 600.00 since two and a half years, 70 m²: 12.00 €/m² = 840.00, capped at 600.00 + 20 % = 720.00.
        long capped = lease("STANDARD", "600.00", "", thisMonth.minusMonths(30).atDay(1));
        // 850.00 is more than 12.00 €/m² × 70 m² = 840.00: no increase.
        long noIncrease = lease("STANDARD", "850.00", "", thisMonth.minusMonths(30).atDay(1));
        // Changed six months ago: within the waiting period.
        long recent = lease("STANDARD", "600.00", "", thisMonth.minusMonths(6).atDay(1));

        long run = preview(manager, "COMPARATIVE_INCREASES", """
                {"propertyId": "%d", "receivedDate": "%s", "perSquareMeter": "12.00",
                 "justification": "Mietspiegel 2026, Feld F4"}""".formatted(propertyId, today), List.of());
        assertThat(items(run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(3);
            json.assertThat().extractingPath("$.items[?(@.targetId == %d)].details.newBaseRent".formatted(capped))
                    .asArray().containsExactly("720.00");
            json.assertThat().extractingPath("$.items[?(@.targetId == %d)].resultCode".formatted(noIncrease))
                    .asArray().containsExactly("NO_INCREASE");
            json.assertThat().extractingPath("$.items[?(@.targetId == %d)].resultCode".formatted(recent))
                    .asArray().containsExactly("WAITING_PERIOD");
        });

        startAndProcess(manager, run);

        assertThat(get(manager, "/api/v1/leases/" + capped + "/rent-increases")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$[0].kind").isEqualTo("COMPARATIVE_RENT");
            json.assertThat().extractingPath("$[0].newBaseRent").isEqualTo(720.0);
            json.assertThat().extractingPath("$[0].justification").isEqualTo("Mietspiegel 2026, Feld F4");
        });
    }

    @Test
    void aFailedItemIsReportedTheOthersAreProcessedAndItCanBeRetried() {
        long leaseA = lease("INDEX", "800.00", indexBase);
        long leaseB = lease("INDEX", "800.00", indexBase);
        long increaseA = draftIncrease(leaseA);
        long increaseB = draftIncrease(leaseB);
        // B already has a rent change on the date the increase would take effect.
        LocalDate effective = thisMonth.plusMonths(2).atDay(1);
        MvcTestResult added = send(HttpMethod.POST, manager, "/api/v1/leases/" + leaseB + "/rent-terms", """
                {"validFrom": "%s", "reason": "AGREEMENT", "components": [{"type": "BASE_RENT", "amount": 810.00},
                 {"type": "UTILITY_PREPAYMENT", "amount": 150.00}]}""".formatted(effective));
        assertThat(added).hasStatusOk();
        long term = ((Number) JsonPath.read(body(added), "$.rentTerms[-1].id")).longValue();

        long run = preview(manager, "RECORD_INCREASE_RECEIPT", "{\"receivedDate\": \"%s\"}".formatted(today),
                List.of(increaseA, increaseB));
        startAndProcess(manager, run);

        assertThat(get(manager, "/api/v1/bulk-runs/" + run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.counts.done").isEqualTo(1);
            json.assertThat().extractingPath("$.counts.failed").isEqualTo(1);
        });
        assertThat(items(run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[1].status").isEqualTo("FAILED");
            json.assertThat().extractingPath("$.items[1].resultCode").isEqualTo("RENT_INCREASE_STATUS");
        });
        long failed = ((Number) JsonPath.read(body(items(run)), "$.items[1].id")).longValue();

        // The cause is removed.
        database.asOwner().deleteFrom(RENT_TERM).where(RENT_TERM.ID.eq(term)).execute();
        assertThat(send(HttpMethod.POST, manager, "/api/v1/bulk-runs/" + run + "/items/" + failed + "/retry", null))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("PENDING");
        runner.run();

        assertThat(get(manager, "/api/v1/bulk-runs/" + run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.counts.done").isEqualTo(2);
            json.assertThat().extractingPath("$.counts.failed").isEqualTo(0);
        });
        assertThat(get(manager, "/api/v1/leases/" + leaseB + "/rent-increases")).bodyJson()
                .extractingPath("$[0].status").isEqualTo("EFFECTIVE");
    }

    @Test
    void aRunThatCannotBeProcessedTellsWhoStartedIt() {
        long run = preview(manager, "INDEX_INCREASES", "{}", List.of(lease("INDEX", "800.00", indexBase)));
        assertThat(send(HttpMethod.POST, manager, "/api/v1/bulk-runs/" + run + "/start",
                "{\"version\": %d}".formatted(version(run)))).hasStatusOk();
        TenantContext.callWithTenant(tenant, () -> {
            service.fail(run);
            service.fail(run);
            return null;
        });

        assertThat(get(manager, "/api/v1/bulk-runs/" + run)).bodyJson().extractingPath("$.status")
                .isEqualTo("FAILED");
        assertThat(database.asOwner().select(TASK.SUBJECT).from(TASK)
                .where(TASK.TENANT_ID.eq(tenant), TASK.KIND.eq("BULK_RUN_FINISHED")).fetch(TASK.SUBJECT))
                .containsExactly("0 / 0 / 1");
    }

    @Test
    void aStoppedRunKeepsItsItemsAndCanBeContinued() {
        long lease = lease("INDEX", "800.00", indexBase);
        long run = preview(manager, "INDEX_INCREASES", "{}", List.of(lease));
        int version = version(run);
        assertThat(send(HttpMethod.POST, manager, "/api/v1/bulk-runs/" + run + "/start",
                "{\"version\": %d}".formatted(version))).hasStatusOk();
        assertThat(send(HttpMethod.POST, manager, "/api/v1/bulk-runs/" + run + "/stop", null)).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("STOPPED");

        runner.run();
        assertThat(get(manager, "/api/v1/bulk-runs/" + run)).bodyJson().extractingPath("$.counts.pending")
                .isEqualTo(1);

        startAndProcess(manager, run);
        assertThat(get(manager, "/api/v1/bulk-runs/" + run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.counts.done").isEqualTo(1);
        });
        // A finished run cannot be started again.
        assertThat(send(HttpMethod.POST, manager, "/api/v1/bulk-runs/" + run + "/start",
                "{\"version\": %d}".formatted(version(run)))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("BULK_RUN_STATUS");
    }

    @Test
    void statementRunsFromCreationToSending() {
        long unitA = unit("A", 60);
        long unitB = unit("B", 40);
        lease(unitA, "STANDARD", "500.00", "", LocalDate.of(2024, 1, 1));
        lease(unitB, "STANDARD", "400.00", "", LocalDate.of(2024, 1, 1));
        bill("BETRKV_01_PUBLIC_CHARGES", "1200.00");
        bill("BETRKV_02_WATER_SUPPLY", "900.00");
        String period = "{\"periodFrom\": \"2025-01-01\", \"periodTo\": \"2025-12-31\"}";

        // Default selection: properties with activated leases in the period and no run for it.
        long create = preview(accountant, "STATEMENT_RUNS", period, List.of());
        assertThat(items(create)).bodyJson().extractingPath("$.items[*].targetId").asArray()
                .containsExactly((int) propertyId);
        startAndProcess(accountant, create);
        assertThat(items(create)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.items[0].details.statements").isEqualTo("2");
        });
        long statementRun = ((Number) JsonPath.read(body(items(create)), "$.items[0].resultId")).longValue();
        assertThat(items(preview(accountant, "STATEMENT_RUNS", period, List.of(propertyId)))).bodyJson()
                .extractingPath("$.items[0].resultCode").isEqualTo("RUN_EXISTS");

        // Letters need a final run.
        assertThat(items(preview(accountant, "STATEMENT_LETTERS", "{}", List.of(statementRun)))).bodyJson()
                .extractingPath("$.items[0].resultCode").isEqualTo("STATEMENT_RUN_NOT_FINAL");
        startAndProcess(accountant, preview(accountant, "STATEMENT_FINALIZE", "{}", List.of(statementRun)));
        assertThat(get(accountant, "/api/v1/statement-runs/" + statementRun)).bodyJson()
                .extractingPath("$.status").isEqualTo("FINAL");

        startAndProcess(accountant, preview(accountant, "PREPAYMENT_ACCEPTANCE", "{}", List.of(statementRun)));
        String statements = body(get(accountant, "/api/v1/statement-runs/" + statementRun + "/statements"));
        List<Object> proposed = JsonPath.read(statements, "$[*].proposedPrepayment");
        List<Object> accepted = JsonPath.read(statements, "$[*].acceptedPrepayment");
        assertThat(accepted).isEqualTo(proposed).doesNotContainNull();

        long letters = preview(accountant, "STATEMENT_LETTERS", "{\"channel\": \"POST\"}", List.of(statementRun));
        startAndProcess(accountant, letters);
        assertThat(get(accountant, "/api/v1/bulk-runs/" + letters + "/document")).hasStatusOk()
                .hasContentType(MediaType.APPLICATION_PDF);

        startAndProcess(accountant, preview(accountant, "STATEMENT_SENDING", "{\"sentDate\": \"2026-02-01\"}",
                List.of(statementRun)));
        assertThat(get(accountant, "/api/v1/statement-runs/" + statementRun + "/statements")).bodyJson()
                .extractingPath("$[*].status").asArray().containsOnly("SENT");
    }

    /** Requirement 217, L41: a broken template stops a run of letters before the first letter. */
    @Test
    void aBrokenTemplateStopsStatementLettersBeforeTheFirstLetter() {
        long statementRun = finalStatementRun(contact);
        // An own English copy, broken by an update; it stops the run although both tenants read German.
        TestUser admin = database.createUser(tenant, "ADMIN");
        String template = "/api/v1/document-templates/UTILITY_STATEMENT/en";
        String shipped = JsonPath.read(body(get(admin, template)), "$.body");
        assertThat(send(HttpMethod.PUT, admin, template, "{\"body\": %s, \"version\": null}".formatted(
                quote(shipped)))).hasStatusOk();
        String letters = request("STATEMENT_LETTERS", "{\"channel\": \"POST\"}", List.of(statementRun));
        int runsBefore = database.asOwner().fetchCount(BULK_RUN, BULK_RUN.TENANT_ID.eq(tenant));

        breakStatementTemplate(true);
        assertThat(send(HttpMethod.POST, accountant, "/api/v1/bulk-runs/previews", letters))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.code").isEqualTo("TEMPLATE_BROKEN");
                    json.assertThat().extractingPath("$.template").isEqualTo("UTILITY_STATEMENT");
                    json.assertThat().extractingPath("$.language").isEqualTo("en");
                });
        assertThat(database.asOwner().fetchCount(BULK_RUN, BULK_RUN.TENANT_ID.eq(tenant))).isEqualTo(runsBefore);

        // Broken after the preview: the start is refused.
        breakStatementTemplate(false);
        long refused = preview(accountant, "STATEMENT_LETTERS", "{\"channel\": \"POST\"}", List.of(statementRun));
        breakStatementTemplate(true);
        assertThat(send(HttpMethod.POST, accountant, "/api/v1/bulk-runs/" + refused + "/start",
                "{\"version\": %d}".formatted(version(refused)))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("TEMPLATE_BROKEN");

        // Broken after the start: the runner stops the run before the first letter and tells who started it.
        breakStatementTemplate(false);
        long run = preview(accountant, "STATEMENT_LETTERS", "{\"channel\": \"POST\"}", List.of(statementRun));
        assertThat(send(HttpMethod.POST, accountant, "/api/v1/bulk-runs/" + run + "/start",
                "{\"version\": %d}".formatted(version(run)))).hasStatusOk();
        breakStatementTemplate(true);
        runner.run();

        assertThat(get(manager, "/api/v1/bulk-runs/" + run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("FAILED");
            json.assertThat().extractingPath("$.counts.failed").isEqualTo(1);
            json.assertThat().extractingPath("$.counts.pending").isEqualTo(0);
        });
        assertThat(items(run)).bodyJson().extractingPath("$.items[0].resultCode").isEqualTo("TEMPLATE_BROKEN");
        assertThat(get(accountant, "/api/v1/statement-runs/" + statementRun + "/statements")).bodyJson()
                .extractingPath("$[*].documentId").asArray().containsOnlyNulls();
        assertThat(database.asOwner().select(TASK.SUBJECT).from(TASK)
                .where(TASK.TENANT_ID.eq(tenant), TASK.KIND.eq("BULK_RUN_FINISHED")).fetch(TASK.SUBJECT))
                .containsOnlyOnce("0 / 0 / 1");
    }

    /**
     * Requirement 217: letters are counted per language (L55), and runs of a property outside Germany carry its
     * jurisdiction, so the dialog warns about the German legal references (L62).
     */
    @Test
    void statementLettersAreCountedPerLanguageAndRunsOutsideGermanyWarn() {
        long english = id(send(HttpMethod.POST, manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Emma", "lastName": "Brown", "correspondenceLanguage": "en"}
                """));
        long statementRun = finalStatementRun(english);
        assertThat(items(preview(accountant, "STATEMENT_LETTERS", "{\"channel\": \"POST\"}",
                List.of(statementRun)))).bodyJson().extractingPath("$.items[0].details").asMap()
                .doesNotContainKey("jurisdiction");

        long letters = preview(accountant, "STATEMENT_LETTERS", "{\"channel\": \"POST\"}", List.of(statementRun));
        assertThat(get(manager, "/api/v1/bulk-runs/" + letters)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.letters.de").isEqualTo(0);
            json.assertThat().extractingPath("$.letters.en").isEqualTo(0);
        });
        startAndProcess(accountant, letters);
        assertThat(get(manager, "/api/v1/bulk-runs/" + letters)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.letters.de").isEqualTo(1);
            json.assertThat().extractingPath("$.letters.en").isEqualTo(1);
        });
        assertThat(items(letters)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].details.lettersDe").isEqualTo("1");
            json.assertThat().extractingPath("$.items[0].details.lettersEn").isEqualTo("1");
        });

        // The property is in Vienna: the previews of letters and sending name the jurisdiction; starting stays possible.
        database.asOwner().execute("UPDATE property SET country_code = 'AT', zip_code = '1060', city = 'Wien' "
                + "WHERE id = ?", propertyId);
        assertThat(items(preview(accountant, "STATEMENT_LETTERS", "{\"channel\": \"POST\"}",
                List.of(statementRun)))).bodyJson().extractingPath("$.items[0].details.jurisdiction").isEqualTo("AT");
        long sending = preview(accountant, "STATEMENT_SENDING", "{\"sentDate\": \"2026-02-01\"}",
                List.of(statementRun));
        assertThat(items(sending)).bodyJson().extractingPath("$.items[0].details.jurisdiction").isEqualTo("AT");
        startAndProcess(accountant, sending);
        assertThat(get(manager, "/api/v1/bulk-runs/" + sending)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.letters.de").isEqualTo(1);
            json.assertThat().extractingPath("$.letters.en").isEqualTo(1);
        });
    }

    @Test
    void permissionsAndIsolation() {
        long lease = lease("INDEX", "800.00", indexBase);
        String request = request("INDEX_INCREASES", "{}", List.of(lease));
        TestUser clerk = database.createUser(tenant, "CLERK");
        TestUser reader = database.createUser(tenant, "READONLY");

        // Rent increases need the approval of leases: not for accountants and clerks.
        assertThat(send(HttpMethod.POST, accountant, "/api/v1/bulk-runs/previews", request))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(HttpMethod.POST, clerk, "/api/v1/bulk-runs/previews", request))
                .hasStatus(HttpStatus.FORBIDDEN);
        long run = preview(manager, "INDEX_INCREASES", "{}", List.of(lease));
        assertThat(send(HttpMethod.POST, accountant, "/api/v1/bulk-runs/" + run + "/start", "{\"version\": 0}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(reader, "/api/v1/bulk-runs/" + run)).hasStatusOk();
        assertThat(get(reader, "/api/v1/bulk-runs/" + run + "/items")).hasStatusOk();

        // Previews are left out of the list until started.
        assertThat(get(reader, "/api/v1/bulk-runs")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);

        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(stranger, "/api/v1/bulk-runs/" + run)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(HttpMethod.POST, stranger, "/api/v1/bulk-runs/previews", request))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors[0].code")
                .isEqualTo("TargetExists");
    }

    @Test
    void indexIncreasesFor500LeasesWithinAMinute() {
        DSLContext owner = database.asOwner();
        owner.execute("""
                INSERT INTO unit (tenant_id, building_id, type, name, area_sqm)
                SELECT %d, %d, 'APARTMENT', 'P-' || n, 50 FROM generate_series(1, 500) n
                """.formatted(tenant, building));
        owner.execute("""
                INSERT INTO lease (tenant_id, property_id, reference, usage, start_date, rent_type, index_base_month,
                                   index_base_value, activated_at)
                SELECT %d, %d, 'P-' || u.id, 'RESIDENTIAL', DATE '%s', 'INDEX', DATE '%s', 117.4, now()
                FROM unit u WHERE u.building_id = %d
                """.formatted(tenant, propertyId, leaseStart, leaseStart, building));
        owner.execute("""
                INSERT INTO lease_unit (tenant_id, lease_id, unit_id)
                SELECT %d, l.id, u.id FROM unit u JOIN lease l ON l.reference = 'P-' || u.id AND l.tenant_id = %d
                WHERE u.building_id = %d
                """.formatted(tenant, tenant, building));
        owner.execute("""
                INSERT INTO rent_term (tenant_id, lease_id, valid_from, reason)
                SELECT %d, l.id, l.start_date, 'INITIAL' FROM lease l WHERE l.tenant_id = %d
                """.formatted(tenant, tenant));
        owner.execute("""
                INSERT INTO rent_component (tenant_id, rent_term_id, type, amount)
                SELECT %d, t.id, 'BASE_RENT', 800 FROM rent_term t WHERE t.tenant_id = %d
                """.formatted(tenant, tenant));
        owner.execute("ANALYZE unit, lease, lease_unit, rent_term, rent_component, rent_increase");

        long start = System.nanoTime();
        long run = preview(manager, "INDEX_INCREASES", "{}", List.of());
        startAndProcess(manager, run);
        long seconds = (System.nanoTime() - start) / 1_000_000_000;

        assertThat(get(manager, "/api/v1/bulk-runs/" + run)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.counts.done").isEqualTo(500);
        });
        assertThat(seconds).as("preview and run of 500 index increases in seconds").isLessThan(60);
    }

    // Helpers

    /** A final statement run of 2025 for two leases of the property: Anna's and one of {@code secondTenant}. */
    private long finalStatementRun(long secondTenant) {
        long unitA = unit("A", 60);
        long unitB = unit("B", 40);
        lease(unitA, "STANDARD", "500.00", "", LocalDate.of(2024, 1, 1));
        lease(unitB, secondTenant, "STANDARD", "400.00", "", LocalDate.of(2024, 1, 1));
        bill("BETRKV_01_PUBLIC_CHARGES", "1200.00");
        bill("BETRKV_02_WATER_SUPPLY", "900.00");
        long create = preview(accountant, "STATEMENT_RUNS",
                "{\"periodFrom\": \"2025-01-01\", \"periodTo\": \"2025-12-31\"}", List.of(propertyId));
        startAndProcess(accountant, create);
        long statementRun = ((Number) JsonPath.read(body(items(create)), "$.items[0].resultId")).longValue();
        startAndProcess(accountant, preview(accountant, "STATEMENT_FINALIZE", "{}", List.of(statementRun)));
        return statementRun;
    }

    /** Breaks the organization's copies of the utility statement as an update renaming a variable would. */
    private void breakStatementTemplate(boolean broken) {
        database.asOwner().execute("UPDATE document_template SET body = replace(body, ?, ?) WHERE tenant_id = ? "
                + "AND type = 'UTILITY_STATEMENT'", broken ? "${balance" : "${saldo",
                broken ? "${saldo" : "${balance", tenant);
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
                .replace("\t", "\\t") + "\"";
    }

    private long preview(TestUser user, String kind, String parameters, List<Long> selection) {
        MvcTestResult result = send(HttpMethod.POST, user, "/api/v1/bulk-runs/previews",
                request(kind, parameters, selection));
        assertThat(result).hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.status").isEqualTo("PREVIEW");
        return id(result);
    }

    private static String request(String kind, String parameters, List<Long> selection) {
        return "{\"kind\": \"%s\", \"parameters\": %s, \"selection\": %s}".formatted(kind, parameters, selection);
    }

    private void startAndProcess(TestUser user, long run) {
        assertThat(send(HttpMethod.POST, user, "/api/v1/bulk-runs/" + run + "/start",
                "{\"version\": %d}".formatted(version(run)))).hasStatusOk().bodyJson().extractingPath("$.status")
                .isEqualTo("QUEUED");
        runner.run();
    }

    private int version(long run) {
        return JsonPath.read(body(get(manager, "/api/v1/bulk-runs/" + run)), "$.version");
    }

    private MvcTestResult items(long run) {
        return get(manager, "/api/v1/bulk-runs/" + run + "/items?size=100");
    }

    private long draftIncrease(long lease) {
        return id(send(HttpMethod.POST, manager, "/api/v1/leases/" + lease + "/rent-increases", """
                {"kind": "INDEX", "newBaseRent": 829.98, "indexNewMonth": "%s"}""".formatted(indexMonth)));
    }

    private long unit(String name, int area) {
        return id(send(HttpMethod.POST, manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "%s", "buildingId": %d, "areaSqm": %d}
                """.formatted(name, building, area)));
    }

    private long lease(String rentType, String baseRent, String extra) {
        return lease(rentType, baseRent, extra, leaseStart);
    }

    private long lease(String rentType, String baseRent, String extra, LocalDate start) {
        return lease(unit("WE " + UUID.randomUUID().toString().substring(0, 8), 70), rentType, baseRent, extra,
                start);
    }

    private long lease(long unit, String rentType, String baseRent, String extra, LocalDate start) {
        return lease(unit, contact, rentType, baseRent, extra, start);
    }

    private long lease(long unit, long tenantContact, String rentType, String baseRent, String extra,
            LocalDate start) {
        return id(send(HttpMethod.POST, manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "%s", "numberOfPersons": 2, "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": %s},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 150.00}], "activate": true%s}
                """.formatted(propertyId, unit, start, rentType, tenantContact, baseRent, extra)));
    }

    private void bill(String costTypeCode, String amount) {
        List<Number> ids = JsonPath.read(body(get(manager, "/api/v1/cost-types")),
                "$[?(@.code == '" + costTypeCode + "')].id");
        id(send(HttpMethod.POST, accountant, "/api/v1/bills", """
                {"propertyId": %d, "costTypeId": %d, "invoiceDate": "2025-03-01", "servicePeriodFrom": "2025-01-01",
                 "servicePeriodTo": "2025-12-31", "grossAmount": %s, "apportionableAmount": %s}
                """.formatted(propertyId, ids.getFirst().longValue(), amount, amount)));
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()))
                .exchange();
    }

    private MvcTestResult send(HttpMethod method, TestUser user, String uri, String json) {
        var request = mvc.method(method).uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.forSubject(user.subject()));
        if (json != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request.exchange();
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
