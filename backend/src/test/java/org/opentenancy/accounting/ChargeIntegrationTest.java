package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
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
import org.opentenancy.shared.jobs.NightlyJobs;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Charges of leases via the REST API and the nightly job (requirement 007). */
@IntegrationTest
class ChargeIntegrationTest {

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
    private ChargeJob job;

    @Autowired
    private NightlyJobs nightly;

    private long tenant;
    private TestUser manager;
    private long propertyId;
    private long unitId;
    private long contactId;

    @BeforeEach
    void createPropertyUnitAndTenant() {
        tenant = database.createOrganization("Charges " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        setUp(manager);
    }

    private void setUp(TestUser user) {
        propertyId = id(post(user, "/api/v1/properties", """
                {"name": "Lindenhof", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """));
        long building = ((Number) JsonPath.read(body(get(user, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unitId = id(post(user, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 70}
                """.formatted(building)));
        contactId = id(post(user, "/api/v1/contacts",
                "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alt\"}"));
    }

    @Test
    void activatingALeaseChargesEveryMonthSinceItsStartAndTheDeposit() {
        long lease = createLease(manager, true);

        // Four months (three past ones and the current one) with two components each, plus the deposit.
        List<BigDecimal> rent = amounts(lease, "RENT");
        assertThat(rent).hasSize(8).allSatisfy(a -> assertThat(a).isIn(new BigDecimal("750.00"),
                new BigDecimal("200.00")));
        assertThat(amounts(lease, "DEPOSIT")).containsExactly(new BigDecimal("2250.00"));
        assertThat(get(manager, charges(lease) + "?sort=dueDate&size=1")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.totalItems").isEqualTo(9);
            json.assertThat().extractingPath("$.items[0].type").isEqualTo("DEPOSIT");
            json.assertThat().extractingPath("$.items[0].origin").isEqualTo("GENERATED");
            json.assertThat().extractingPath("$.items[0].openAmount").isEqualTo(2250.0);
        });
        assertThat(get(manager, "/api/v1/leases/" + lease + "/account")).bodyJson().extractingPath("$.charged")
                .isNotNull();

        // Running the generator again creates nothing new.
        nightly.runNow(job);
        assertThat(database.asOwner().fetchCount(CHARGE, CHARGE.LEASE_ID.eq(lease))).isEqualTo(9);
    }

    @Test
    void retroactiveChangesCreateCorrections() {
        long lease = createLease(manager, true);
        LocalDate increase = start.plusMonths(1);

        // Base rent 750.00 → 780.00 from the second month: +30.00 for each of the three months already charged.
        assertThat(post(manager, "/api/v1/leases/" + lease + "/rent-terms", """
                {"validFrom": "%s", "reason": "AGREEMENT", "components": [
                 {"type": "BASE_RENT", "amount": 780.00}, {"type": "UTILITY_PREPAYMENT", "amount": 200.00}]}
                """.formatted(increase))).hasStatusOk();
        List<BigDecimal> corrections = database.asOwner().select(CHARGE.AMOUNT).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(lease), CHARGE.ORIGIN.eq("CORRECTION")).fetch(CHARGE.AMOUNT);
        assertThat(corrections).hasSize(3).allSatisfy(a -> assertThat(a).isEqualByComparingTo("30.00"));
        assertThat(database.asOwner().select(CHARGE.DUE_DATE).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(lease), CHARGE.ORIGIN.eq("CORRECTION")).fetch(CHARGE.DUE_DATE))
                .containsOnly(today);

        // Ending the lease at the end of the previous month removes the current month by negative corrections.
        int version = ((Number) JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.version"))
                .intValue();
        assertThat(put(manager, "/api/v1/leases/" + lease, """
                {"unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "endDate": "%s",
                 "rentType": "STANDARD", "version": %d}
                """.formatted(unitId, start, YearMonth.from(today).minusMonths(1).atEndOfMonth(), version)))
                .hasStatusOk();
        BigDecimal currentMonth = database.asOwner().select(DSL.sum(CHARGE.AMOUNT)).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(lease), CHARGE.TYPE.eq("RENT"),
                        CHARGE.PERIOD_FROM.ge(YearMonth.from(today).atDay(1)))
                .fetchSingle().value1();
        assertThat(currentMonth).isEqualByComparingTo("0.00");
    }

    @Test
    void anOwnDueDateMovesOnlyChargesThatAreNotYetDue() {
        // Requirement 066, decision 220: months already due keep their due date; an unpaid charge of the current
        // month that is not yet due follows the new rule.
        long lease = createLease(manager, true);
        List<LocalDate> before = dueDates(lease);
        int version = ((Number) JsonPath.read(body(get(manager, "/api/v1/leases/" + lease)), "$.version"))
                .intValue();

        assertThat(put(manager, "/api/v1/leases/" + lease, """
                {"unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "rentType": "STANDARD",
                 "rentDueRule": "DAY_OF_MONTH", "rentDueDay": 31, "version": %d}
                """.formatted(unitId, start, version))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(put(manager, "/api/v1/leases/" + lease, """
                {"unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "rentType": "STANDARD",
                 "rentDueRule": "LAST_DAY", "version": %d}
                """.formatted(unitId, start, version))).hasStatusOk().bodyJson()
                .extractingPath("$.rentDueRule").isEqualTo("LAST_DAY");

        List<LocalDate> after = dueDates(lease);
        assertThat(after.subList(0, after.size() - 1)).isEqualTo(before.subList(0, before.size() - 1));
        LocalDate current = before.getLast();
        assertThat(after.getLast()).isEqualTo(current.isAfter(today) ? YearMonth.from(today).atEndOfMonth()
                : current);
    }

    /** Due dates of the base rent charges, oldest first. */
    private List<LocalDate> dueDates(long lease) {
        return database.asOwner().select(CHARGE.DUE_DATE).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(lease), CHARGE.TYPE.eq("RENT"), CHARGE.RENT_COMPONENT_TYPE.eq("BASE_RENT"))
                .orderBy(CHARGE.PERIOD_FROM).fetch(CHARGE.DUE_DATE);
    }

    @Test
    void draftsGetNoChargesAndLeasesWithChargesCannotBeDeleted() {
        long draft = createLease(manager, false);
        assertThat(database.asOwner().fetchCount(CHARGE, CHARGE.LEASE_ID.eq(draft))).isZero();

        long lease = createLease2(manager);
        assertThat(delete(manager, "/api/v1/leases/" + lease + "?version=1")).hasStatus(HttpStatus.CONFLICT)
                .bodyJson().extractingPath("$.code").isEqualTo("LEASE_IN_USE");
    }

    @Test
    void accountantsRecordManualChargesAndGeneratedOnesCannotBeChanged() {
        long lease = createLease(manager, true);
        TestUser accountant = database.createUser(tenant, "ACCOUNTANT");
        TestUser reader = database.createUser(tenant, "READONLY");
        String manual = """
                {"amount": 85.50, "dueDate": "%s", "description": "Schlüsselersatz"}
                """.formatted(today);

        long charge = id(post(accountant, charges(lease), manual));
        assertThat(get(accountant, charges(lease) + "?sort=dueDate,desc&size=100")).hasStatusOk();
        assertThat(put(accountant, charges(lease) + "/" + charge, """
                {"amount": 90.00, "dueDate": "%s", "description": "Schlüsselersatz", "version": 0}
                """.formatted(today))).hasStatusOk().bodyJson().extractingPath("$.amount").isEqualTo(90.0);
        assertThat(post(reader, charges(lease), manual)).hasStatus(HttpStatus.FORBIDDEN);

        long generated = database.asOwner().select(CHARGE.ID).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(lease), CHARGE.ORIGIN.eq("GENERATED")).limit(1).fetchSingle(CHARGE.ID);
        assertThat(delete(accountant, charges(lease) + "/" + generated + "?version=0"))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("CHARGE_NOT_MANUAL");
        assertThat(delete(accountant, charges(lease) + "/" + charge + "?version=1"))
                .hasStatus(HttpStatus.NO_CONTENT);

        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(stranger, charges(lease))).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void theAccountingStartLimitsChargesOfOlderLeases() {
        TestUser admin = database.createUser(tenant, "ADMIN");
        int version = ((Number) JsonPath.read(body(get(admin, "/api/v1/organization")), "$.version")).intValue();
        assertThat(put(admin, "/api/v1/organization", """
                {"name": "Charges", "accountingStartDate": "%s", "version": %d}
                """.formatted(today, version))).hasStatusOk().bodyJson()
                .extractingPath("$.accountingStartDate").isEqualTo(YearMonth.from(today).atDay(1).toString());

        long lease = createLease(manager, true);

        // Only the current month; the deposit was due before the accounting start.
        assertThat(amounts(lease, "RENT")).hasSize(2);
        assertThat(amounts(lease, "DEPOSIT")).isEmpty();
    }

    @Test
    void theJobGeneratesMissingChargesForAllOrganizations() {
        long lease = createLease(manager, true);
        long otherTenant = database.createOrganization("Other charges " + UUID.randomUUID());
        TestUser otherManager = database.createUser(otherTenant, "MANAGER");
        setUp(otherManager);
        long otherLease = createLease(otherManager, true);
        LocalDate currentMonth = YearMonth.from(today).atDay(1);
        database.asOwner().deleteFrom(CHARGE).where(CHARGE.LEASE_ID.in(lease, otherLease),
                CHARGE.PERIOD_FROM.ge(currentMonth)).execute();

        nightly.runNow(job);

        assertThat(database.asOwner().fetchCount(CHARGE, CHARGE.LEASE_ID.eq(lease),
                CHARGE.PERIOD_FROM.ge(currentMonth))).isEqualTo(2);
        assertThat(database.asOwner().fetchCount(CHARGE, CHARGE.LEASE_ID.eq(otherLease),
                CHARGE.PERIOD_FROM.ge(currentMonth))).isEqualTo(2);
    }

    private long createLease(TestUser user, boolean activate) {
        return id(post(user, "/api/v1/leases", """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "rentType": "STANDARD", "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 750.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 200.00}],
                 "deposit": {"type": "CASH", "amount": 2250.00}, "activate": %s}
                """.formatted(propertyId, unitId, start, contactId, activate)));
    }

    /** A second activated lease of the same unit, after the first one could not overlap: a new unit. */
    private long createLease2(TestUser user) {
        long building = ((Number) JsonPath.read(body(get(user, "/api/v1/properties/" + propertyId)),
                "$.buildings[0].id")).longValue();
        unitId = id(post(user, "/api/v1/properties/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 02", "buildingId": %d, "areaSqm": 60}
                """.formatted(building)));
        return createLease(user, true);
    }

    private List<BigDecimal> amounts(long lease, String type) {
        return database.asOwner().select(CHARGE.AMOUNT).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(lease), CHARGE.TYPE.eq(type)).fetch(CHARGE.AMOUNT);
    }

    private static String charges(long lease) {
        return "/api/v1/leases/" + lease + "/charges";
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
