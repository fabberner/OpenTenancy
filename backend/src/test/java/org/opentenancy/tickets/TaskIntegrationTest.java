package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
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

/** Tasks, generated tasks and components via the REST API (requirement 017). */
@IntegrationTest
class TaskIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    @Autowired
    private TaskService service;

    private final LocalDate today = BusinessDays.today();
    private long tenant;
    private TestUser manager;
    private TestUser accountant;
    private long propertyId;
    private long building;
    private long flat;

    @BeforeEach
    void createProperty() {
        tenant = database.createOrganization("Tasks " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        accountant = database.createUser(tenant, "ACCOUNTANT");
        propertyId = id(post(manager, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        building = ((Number) JsonPath.read(body(get(manager, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        flat = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
    }

    @Test
    void manualTasksAreAssignedCompletedAndReopened() {
        // The user's name comes from the token when the application is opened.
        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + tokens.forSubject(manager.subject(), "Mia Manager")).exchange()).hasStatusOk();
        assertThat(get(accountant, "/api/v1/users")).bodyJson().extractingPath("$[0].displayName")
                .isEqualTo("Mia Manager");

        long task = id(post(accountant, "/api/v1/tasks", """
                {"type": "CALL", "title": "Hausmeister anrufen", "dueDate": "%s", "assigneeId": %d,
                 "propertyId": %d}
                """.formatted(today.minusDays(1), manager.userId(), propertyId)));
        assertThat(get(manager, "/api/v1/tasks?scope=MINE&due=OVERDUE")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
            json.assertThat().extractingPath("$.items[0].assigneeName").isEqualTo("Mia Manager");
            json.assertThat().extractingPath("$.items[0].propertyName").isEqualTo("Lindenhof");
        });
        assertThat(get(manager, "/api/v1/tasks/summary")).bodyJson().extractingPath("$.dueForMe").isEqualTo(1);
        assertThat(get(accountant, "/api/v1/tasks?scope=MINE")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);
        assertThat(get(manager, "/api/v1/tasks?sort=title,desc")).hasStatusOk();
        assertThat(get(manager, "/api/v1/tasks?propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);

        assertThat(post(manager, "/api/v1/tasks/" + task + "/completion", "{\"version\": 0}")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("DONE");
        assertThat(put(manager, "/api/v1/tasks/" + task, """
                {"type": "CALL", "title": "x", "dueDate": "%s", "version": 1}
                """.formatted(today))).hasStatus(HttpStatus.CONFLICT);
        assertThat(get(manager, "/api/v1/tasks?open=false")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(1);
        assertThat(post(manager, "/api/v1/tasks/" + task + "/reopening", "{\"version\": 1}")).hasStatusOk()
                .bodyJson().extractingPath("$.status").isEqualTo("OPEN");
        assertThat(post(accountant, "/api/v1/tasks", "{\"type\": \"CALL\", \"dueDate\": \"%s\"}".formatted(today)))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aServiceContractRemindsOfTheLastDayOfNotice() {
        long provider = id(post(manager, "/api/v1/contacts", """
                {"kind": "COMPANY", "companyName": "Winterdienst Frost", "serviceProvider": true}
                """));
        // Requirement 174: notice of 10 days to the end of a month, so the last day is always within 30 days.
        long contract = id(post(manager, "/api/v1/service-contracts", """
                {"propertyId": %d, "contactId": %d, "subject": "Winterdienst", "startDate": "2024-01-01",
                 "noticeAmount": 10, "noticeUnit": "DAYS", "noticeTo": "MONTH"}
                """.formatted(propertyId, provider)));
        LocalDate end = today.withDayOfMonth(today.lengthOfMonth());
        LocalDate lastDay = end.minusDays(10).isBefore(today)
                ? today.plusMonths(1).withDayOfMonth(today.plusMonths(1).lengthOfMonth()).minusDays(10)
                : end.minusDays(10);

        assertThat(generate()).isEqualTo(1);
        assertThat(get(manager, "/api/v1/tasks?propertyId=" + propertyId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].kind").isEqualTo("CONTRACT_NOTICE");
            json.assertThat().extractingPath("$.items[0].subject").isEqualTo("Winterdienst (Winterdienst Frost)");
            json.assertThat().extractingPath("$.items[0].dueDate").isEqualTo(lastDay.toString());
        });

        // Notice given: the reminder closes itself.
        assertThat(post(manager, "/api/v1/service-contracts/" + contract + "/notice", """
                {"noticeDate": "%s", "endDate": "%s", "version": 0}
                """.formatted(today, lastDay.plusDays(10)))).hasStatusOk();
        generate();
        assertThat(get(manager, "/api/v1/tasks?open=false")).bodyJson()
                .extractingPath("$.items[0].autoClosed").isEqualTo(true);
    }

    @Test
    void generatedTasksAreCreatedOnceAndClosedWhenTheirReasonIsGone() {
        long meter = id(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {"unitId": %d, "officialId": "KW-1", "type": "COLD_WATER", "measurementUnit": "M3",
                 "calibratedUntil": "%s"}
                """.formatted(flat, today.plusMonths(3).plusDays(10))));

        assertThat(generate()).isEqualTo(1);
        assertThat(generate()).isZero();
        assertThat(get(manager, "/api/v1/tasks?propertyId=" + propertyId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].kind").isEqualTo("METER_CALIBRATION");
            json.assertThat().extractingPath("$.items[0].subject").isEqualTo("KW-1");
            json.assertThat().extractingPath("$.items[0].generated").isEqualTo(true);
            json.assertThat().extractingPath("$.items[0].unitName").isEqualTo("WE 01");
        });

        // Calibrated again: the task closes itself.
        assertThat(put(manager, "/api/v1/properties/" + propertyId + "/meters/" + meter, """
                {"unitId": %d, "officialId": "KW-1", "type": "COLD_WATER", "measurementUnit": "M3",
                 "calibratedUntil": "%s", "version": 0}
                """.formatted(flat, today.plusYears(6)))).hasStatusOk();
        generate();
        assertThat(get(manager, "/api/v1/tasks?open=false")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.items[0].autoClosed").isEqualTo(true);
        });
    }

    @Test
    void generatedTasksGoToTheResponsibleUserOfTheProperty() {
        assertThat(put(manager, "/api/v1/properties/" + propertyId, """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}, "responsibleUserId": %d, "version": 0}
                """.formatted(accountant.userId()))).hasStatusOk();
        post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {"unitId": %d, "officialId": "KW-2", "type": "COLD_WATER", "measurementUnit": "M3",
                 "calibratedUntil": "%s"}
                """.formatted(flat, today.plusMonths(3).plusDays(10)));

        assertThat(generate()).isEqualTo(1);
        assertThat(get(accountant, "/api/v1/tasks?scope=MINE")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
            json.assertThat().extractingPath("$.items[0].kind").isEqualTo("METER_CALIBRATION");
        });
    }

    @Test
    void aBudgetThatDoesNotContinueRemindsTheResponsibleUserUntilTheNextBudgetIsActive() {
        // Requirement 215 (decisions 105, 612): the budget of last year does not continue, so no house money has
        // been charged since 1 January; the task was due on 31 December and is overdue now.
        int year = today.getYear();
        assertThat(put(manager, "/api/v1/properties/" + propertyId, """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}, "responsibleUserId": %d, "version": 0}
                """.formatted(accountant.userId()))).hasStatusOk();
        long community = community(null);
        activateBudget(community, year - 1, false);

        assertThat(generate()).isEqualTo(1);
        assertThat(get(accountant, "/api/v1/tasks?scope=MINE")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(1);
            json.assertThat().extractingPath("$.items[0].kind").isEqualTo("BUDGET_MISSING");
            json.assertThat().extractingPath("$.items[0].subject").isEqualTo("WEG Lindenhof " + year);
            json.assertThat().extractingPath("$.items[0].dueDate").isEqualTo((year - 1) + "-12-31");
        });

        // A draft of the next budget charges nothing: the task stays.
        long next = id(post(manager, "/api/v1/communities/" + community + "/budgets", "{\"year\": " + year + "}"));
        assertThat(generate()).isZero();
        assertThat(get(accountant, "/api/v1/tasks?scope=MINE")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);

        // Activated: the task closes itself.
        activate(next, year, true);
        generate();
        assertThat(get(accountant, "/api/v1/tasks?scope=MINE")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        assertThat(get(manager, "/api/v1/tasks?open=false")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].kind").isEqualTo("BUDGET_MISSING");
            json.assertThat().extractingPath("$.items[0].autoClosed").isEqualTo(true);
        });
    }

    @Test
    void noBudgetReminderWhenTheManagementEndsWithTheYear() {
        int year = today.getYear();
        long community = community((year - 1) + "-12-31");
        activateBudget(community, year - 1, false);

        assertThat(generate()).isZero();
    }

    /** A WEG on the property: one unit with all 1000 shares and one owner. */
    private long community(String managementEnd) {
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/allocation-values",
                "{\"unitId\": %d, \"value\": 1000}".formatted(flat))).hasStatus(HttpStatus.CREATED);
        long owner = id(post(manager, "/api/v1/contacts", """
                {"kind": "PERSON", "firstName": "Erika", "lastName": "Eigen"}
                """));
        id(post(manager, "/api/v1/properties/" + propertyId + "/ownerships", """
                {"ownerContactId": %d, "unitId": %d, "shareNumerator": 1, "shareDenominator": 1}
                """.formatted(owner, flat)));
        return id(post(manager, "/api/v1/properties/" + propertyId + "/community", """
                {"name": "WEG Lindenhof", "totalShares": 1000, "votingPrinciple": "HEAD",
                 "managementStart": "%d-01-01", "managementEnd": %s}
                """.formatted(today.getYear() - 1, managementEnd == null ? "null" : "\"" + managementEnd + "\"")));
    }

    private void activateBudget(long community, int year, boolean continues) {
        long budget = id(post(manager, "/api/v1/communities/" + community + "/budgets", "{\"year\": " + year + "}"));
        activate(budget, year, continues);
    }

    private void activate(long budget, int year, boolean continues) {
        assertThat(put(manager, "/api/v1/budgets/" + budget + "/lines", """
                {"version": 0, "lines": [{"kind": "FEE", "amount": 1200.00, "allocationKey": "UNITS"}]}
                """)).hasStatusOk();
        assertThat(post(manager, "/api/v1/budgets/" + budget + "/activation", """
                {"activeFrom": "%d-01", "continues": %s, "resolutionDate": "%d-01-01", "version": 1}
                """.formatted(year, continues, year))).hasStatusOk();
    }

    @Test
    void completingAnInspectionTaskPlansTheNextInspection() {
        long component = id(post(manager, "/api/v1/properties/" + propertyId + "/components", """
                {"buildingId": %d, "type": "SMOKE_DETECTOR", "name": "Rauchwarnmelder", "location": "alle Wohnungen"}
                """.formatted(building)));
        // Requirement 175: the yearly inspection of the component, last done almost a year ago.
        assertThat(post(manager, "/api/v1/inspections", """
                {"propertyId": %d, "componentId": %d, "kind": "SMOKE_ALARMS", "name": "Rauchwarnmelder prüfen",
                 "intervalMonths": 12, "lastDate": "%s"}
                """.formatted(propertyId, component, today.minusMonths(12).plusDays(10))))
                .hasStatus(HttpStatus.CREATED);
        assertThat(get(manager, "/api/v1/properties/" + propertyId + "/components")).bodyJson()
                .extractingPath("$[0].nextInspection").isEqualTo(today.plusDays(10).toString());

        List<Integer> ids = JsonPath.read(body(get(accountant, "/api/v1/tasks?type=MAINTENANCE")), "$.items[*].id");
        assertThat(ids).hasSize(1);
        assertThat(post(accountant, "/api/v1/tasks/" + ids.getFirst() + "/completion",
                "{\"version\": 0, \"date\": \"%s\"}".formatted(today))).hasStatusOk();

        assertThat(get(manager, "/api/v1/properties/" + propertyId + "/components")).bodyJson()
                .extractingPath("$[0].nextInspection").isEqualTo(today.plusYears(1).toString());
        assertThat(get(accountant, "/api/v1/tasks?type=MAINTENANCE")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);
        assertThat(delete(manager, "/api/v1/properties/" + propertyId + "/components/" + component + "?version=0"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void boardMovesKeepTasksActiveUntilDoneAndShowDoneOnesOfThirtyDays() {
        long task = id(post(manager, "/api/v1/tasks", """
                {"type": "CALL", "title": "Rückruf", "dueDate": "%s", "assigneeId": %d}
                """.formatted(today.minusDays(1), manager.userId())));

        assertThat(put(manager, "/api/v1/tasks/" + task + "/status", "{\"status\": \"IN_PROGRESS\", \"version\": 0}"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("IN_PROGRESS");
        // Still open: in the list, the board column and the badge.
        assertThat(get(manager, "/api/v1/tasks")).bodyJson().extractingPath("$.totalItems").isEqualTo(1);
        assertThat(get(manager, "/api/v1/tasks?status=IN_PROGRESS")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(1);
        assertThat(get(manager, "/api/v1/tasks?status=OPEN")).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);
        assertThat(get(manager, "/api/v1/tasks/summary")).bodyJson().extractingPath("$.dueForMe").isEqualTo(1);
        // A stale version is refused.
        assertThat(put(manager, "/api/v1/tasks/" + task + "/status", "{\"status\": \"WAITING\", \"version\": 0}"))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(put(manager, "/api/v1/tasks/" + task + "/status", "{\"status\": \"WAITING\", \"version\": 1}"))
                .hasStatusOk();
        assertThat(put(manager, "/api/v1/tasks/" + task + "/status", "{\"status\": \"DONE\", \"version\": 2}"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("DONE");
        assertThat(get(manager, "/api/v1/tasks?status=DONE&doneWithinDays=30")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
        assertThat(get(manager, "/api/v1/tasks/summary")).bodyJson().extractingPath("$.dueForMe").isEqualTo(0);
        // Moved back from done: reopened in that column.
        assertThat(put(manager, "/api/v1/tasks/" + task + "/status", "{\"status\": \"WAITING\", \"version\": 3}"))
                .hasStatusOk().bodyJson().extractingPath("$.doneAt").isNull();
        assertThat(get(manager, "/api/v1/tasks?status=DONE&doneWithinDays=30")).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        TestUser reader = database.createUser(tenant, "READONLY");
        assertThat(put(reader, "/api/v1/tasks/" + task + "/status", "{\"status\": \"OPEN\", \"version\": 4}"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void generatedTasksInProgressAreStillClosedWhenTheirReasonIsGone() {
        long meter = id(post(manager, "/api/v1/properties/" + propertyId + "/meters", """
                {"unitId": %d, "officialId": "KW-3", "type": "COLD_WATER", "measurementUnit": "M3",
                 "calibratedUntil": "%s"}
                """.formatted(flat, today.plusMonths(3).plusDays(10))));
        generate();
        int task = JsonPath.read(body(get(manager, "/api/v1/tasks?propertyId=" + propertyId)), "$.items[0].id");
        assertThat(put(manager, "/api/v1/tasks/" + task + "/status", "{\"status\": \"WAITING\", \"version\": 0}"))
                .hasStatusOk();

        assertThat(put(manager, "/api/v1/properties/" + propertyId + "/meters/" + meter, """
                {"unitId": %d, "officialId": "KW-3", "type": "COLD_WATER", "measurementUnit": "M3",
                 "calibratedUntil": "%s", "version": 0}
                """.formatted(flat, today.plusYears(6)))).hasStatusOk();
        generate();

        assertThat(get(manager, "/api/v1/tasks/" + task)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.status").isEqualTo("DONE");
            json.assertThat().extractingPath("$.autoClosed").isEqualTo(true);
        });
    }

    @Test
    void leaseEndsAndRoles() {
        long lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "2024-01-01",
                 "endDate": "%s", "rentType": "STANDARD", "parties": [],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00}], "activate": false}
                """.formatted(propertyId, flat, today.plusDays(20))));
        generate();
        // Draft leases are not watched.
        assertThat(get(manager, "/api/v1/tasks?leaseId=" + lease)).bodyJson().extractingPath("$.totalItems")
                .isEqualTo(0);

        TestUser reader = database.createUser(tenant, "READONLY");
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        long task = id(post(manager, "/api/v1/tasks", """
                {"type": "REMINDER", "title": "Mieter erinnern", "dueDate": "%s", "leaseId": %d}
                """.formatted(today, lease)));
        assertThat(get(manager, "/api/v1/tasks/" + task)).bodyJson().extractingPath("$.propertyId")
                .isEqualTo((int) propertyId);
        assertThat(post(reader, "/api/v1/tasks", "{\"type\": \"CALL\", \"title\": \"x\", \"dueDate\": \"%s\"}"
                .formatted(today))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(accountant, "/api/v1/properties/" + propertyId + "/components", """
                {"buildingId": %d, "type": "OTHER", "name": "x"}
                """.formatted(building))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(get(stranger, "/api/v1/tasks/" + task)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void energyCertificatesAndInsurancePoliciesAreRenewedSixtyDaysBeforeTheyExpire() {
        LocalDate berlinToday = LocalDate.now(ZoneId.of("Europe/Berlin"));
        for (String category : new String[] {"ENERGY_CERTIFICATE", "HOUSING_ENTITLEMENT"}) {
            database.asOwner().insertInto(DOCUMENT).set(DOCUMENT.TENANT_ID, tenant)
                    .set(DOCUMENT.PROPERTY_ID, propertyId).set(DOCUMENT.FILE_NAME, category + ".pdf")
                    .set(DOCUMENT.MIME_TYPE, "application/pdf").set(DOCUMENT.SIZE_BYTES, 1L)
                    .set(DOCUMENT.SHA256, "0".repeat(64)).set(DOCUMENT.STORAGE_KEY, UUID.randomUUID().toString())
                    .set(DOCUMENT.CATEGORY, category).set(DOCUMENT.VALID_UNTIL, berlinToday.plusDays(50)).execute();
        }

        generate();

        // Only the energy certificate (a WBS needs no renewal, decision 138).
        assertThat(get(manager, "/api/v1/tasks?propertyId=" + propertyId)).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[?(@.kind == 'DOCUMENT_EXPIRY')].subject").asArray()
                    .containsExactly("ENERGY_CERTIFICATE.pdf");
            json.assertThat().extractingPath("$.items[?(@.kind == 'DOCUMENT_EXPIRY')].dueDate").asArray()
                    .containsExactly(berlinToday.minusDays(10).toString());
        });
    }

    @Test
    void subsidizedHousingGivesConfirmationAndWbsTasksUntilResolved() {
        // Requirement 048: a binding that ended last week and a lease of a subsidized flat without WBS.
        long ended = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 07", "buildingId": %d, "areaSqm": 60,
                 "subsidizedHousing": true, "subsidyBindingUntil": "%s"}
                """.formatted(building, today.minusDays(7))));
        long subsidized = id(post(manager, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 08", "buildingId": %d, "areaSqm": 60,
                 "subsidizedHousing": true, "subsidyBindingUntil": "%s"}
                """.formatted(building, today.plusYears(5))));
        long tenantContact = id(post(manager, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Lena\", \"lastName\": \"Neumann\"}"));
        long lease = id(post(manager, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 500.00}], "numberOfPersons": 1,
                 "activate": true}
                """.formatted(propertyId, subsidized, today.withDayOfMonth(1), tenantContact)));

        generate();
        assertThat(get(manager, "/api/v1/tasks?propertyId=" + propertyId + "&sort=dueDate")).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.items[*].kind").asArray()
                            .contains("SUBSIDY_END_CONFIRM", "WBS_CHECK");
                    json.assertThat().extractingPath("$.items[?(@.kind == 'WBS_CHECK')].leaseId").asArray()
                            .containsExactly((int) lease);
                    json.assertThat().extractingPath("$.items[?(@.kind == 'SUBSIDY_END_CONFIRM')].dueDate")
                            .asArray().containsExactly(today.minusDays(6).toString());
                });

        // Resolved: the exemption and the confirmation close both tasks.
        assertThat(put(manager, "/api/v1/leases/" + lease + "/subsidy-exemption",
                "{\"grantedOn\": \"%s\", \"reason\": \"Freistellung\"}".formatted(today))).hasStatusOk();
        assertThat(post(manager, "/api/v1/properties/" + propertyId + "/units/" + ended + "/subsidy-end",
                "{\"outcome\": \"ENDED\", \"version\": 0}")).hasStatusOk();
        generate();
        assertThat(get(manager, "/api/v1/tasks?propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.items[*].kind").asArray().doesNotContain("SUBSIDY_END_CONFIRM", "WBS_CHECK");
    }

    private int generate() {
        return TenantContext.callWithTenant(tenant, service::generate);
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
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
