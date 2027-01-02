package org.opentenancy.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.opentenancy.jooq.Tables.CHARGE;

import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Leases via the REST API (requirement 006). */
@IntegrationTest
class LeaseIntegrationTest {

    private static final String PROPERTIES = "/api/v1/properties";
    private static final String CONTACTS = "/api/v1/contacts";
    private static final String LEASES = "/api/v1/leases";
    // Per test, not static: a run across midnight would compare with the date of yesterday.
    private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
    private final LocalDate leaseStart = today.minusYears(2).withDayOfMonth(1);

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private long tenant;
    private TestUser manager;
    private long propertyId;
    private long flat;
    private long garage;
    private long anna;
    private long ben;

    @BeforeEach
    void createPropertyWithUnitsAndContacts() {
        tenant = database.createOrganization("Leases " + UUID.randomUUID());
        manager = database.createUser(tenant, "MANAGER");
        propertyId = createProperty("Lindenhof");
        long building = ((Number) JsonPath.read(body(get(PROPERTIES + "/" + propertyId)), "$.buildings[0].id"))
                .longValue();
        flat = id(post(PROPERTIES + "/" + propertyId + "/units", """
                {"type": "APARTMENT", "name": "WE 01", "buildingId": %d, "areaSqm": 72.50}
                """.formatted(building)));
        garage = id(post(PROPERTIES + "/" + propertyId + "/units", """
                {"type": "GARAGE", "name": "Garage 1", "buildingId": %d}
                """.formatted(building)));
        anna = id(post(CONTACTS, "{\"kind\": \"PERSON\", \"firstName\": \"Anna\", \"lastName\": \"Alt\"}"));
        ben = id(post(CONTACTS, "{\"kind\": \"PERSON\", \"firstName\": \"Ben\", \"lastName\": \"Berg\"}"));
    }

    @Test
    void createsAnActivatedLeaseWithAllPartsAndListsIt() {
        MvcTestResult created = post(LEASES, lease(leaseStart, null, true, "2175.00", flat, garage));
        assertThat(created).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.reference").asString().matches("M-\\d{6}");
            json.assertThat().extractingPath("$.status").isEqualTo("ACTIVE");
            json.assertThat().extractingPath("$.units[*].name").asArray().containsExactly("Garage 1", "WE 01");
            json.assertThat().extractingPath("$.parties[*].contactName").asArray().containsExactly("Alt, Anna",
                    "Berg, Ben");
            json.assertThat().extractingPath("$.parties[1].role").isEqualTo("GUARANTOR");
            json.assertThat().extractingPath("$.rentTerms[0].reason").isEqualTo("INITIAL");
            json.assertThat().extractingPath("$.rentTerms[0].total").isEqualTo(1010.0);
            json.assertThat().extractingPath("$.rentTerms[0].current").isEqualTo(true);
            json.assertThat().extractingPath("$.deposit.amount").isEqualTo(2175.0);
            json.assertThat().extractingPath("$.depositAboveLimit").isEqualTo(false);
            json.assertThat().extractingPath("$.occupancy[0].numberOfPersons").isEqualTo(2);
            // 725.00 ÷ 72.50 m² = 10.00; the garage does not count.
            json.assertThat().extractingPath("$.baseRentPerSqm").isEqualTo(10.0);
        });
        long id = id(created);

        assertThat(get(LEASES + "?q=alt")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[*].id").asArray().containsExactly((int) id);
            json.assertThat().extractingPath("$.items[0].tenantNames").asArray().containsExactly("Alt, Anna");
            json.assertThat().extractingPath("$.items[0].unitNames").asArray().containsExactly("Garage 1", "WE 01");
            json.assertThat().extractingPath("$.items[0].currentRent").isEqualTo(1010.0);
        });
        assertThat(get(LEASES + "?status=ACTIVE&propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(1);
        assertThat(get(LEASES + "?status=DRAFT&propertyId=" + propertyId)).bodyJson()
                .extractingPath("$.totalItems").isEqualTo(0);
        // Several statuses: any of them (requirement 043).
        assertThat(get(LEASES + "?status=DRAFT&status=ACTIVE&propertyId=" + propertyId + "&sort=endDate,desc"))
                .bodyJson().extractingPath("$.totalItems").isEqualTo(1);
        assertThat(get(PROPERTIES + "/" + propertyId + "/leases")).bodyJson()
                .extractingPath("$[*].id").asArray().containsExactly((int) id);
        assertThat(get(CONTACTS + "/" + ben + "/leases")).bodyJson()
                .extractingPath("$[*].id").asArray().containsExactly((int) id);
        // Requirement 137: the property list counts the units let today (both units of this lease) and open tickets.
        assertThat(get(PROPERTIES + "?q=Lindenhof")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.items[0].unitCount").isEqualTo(2);
            json.assertThat().extractingPath("$.items[0].occupiedUnits").isEqualTo(2);
            json.assertThat().extractingPath("$.items[0].openTickets").isEqualTo(0);
        });
    }

    @Test
    void activatedLeasesOfAUnitMustNotOverlap() {
        id(post(LEASES, lease(leaseStart, today.plusMonths(1), true, null, flat)));

        assertValidationError(post(LEASES, lease(today.plusMonths(1), null, true, null, flat)), "unitIds",
                "UnitLeased");
        long successor = id(post(LEASES, lease(today.plusMonths(1).plusDays(1), null, true, null, flat)));
        assertThat(get(LEASES + "/" + successor)).bodyJson().extractingPath("$.status").isEqualTo("FUTURE");

        long draft = id(post(LEASES, lease(leaseStart, null, false, null, flat)));
        assertThat(get(LEASES + "/" + draft)).bodyJson().extractingPath("$.status").isEqualTo("DRAFT");
        assertValidationError(post(LEASES + "/" + draft + "/activate", "{\"version\": 0}"), "unitIds", "UnitLeased");
    }

    @Test
    void activationNeedsATenant() {
        String withoutTenant = lease(leaseStart, null, true, null, flat).replace("\"role\": \"TENANT\"",
                "\"role\": \"GUARANTOR\"");
        assertValidationError(post(LEASES, withoutTenant), "parties", "TenantRequired");

        long draft = id(post(LEASES, withoutTenant.replace("\"activate\": true", "\"activate\": false")));
        assertConflict(post(LEASES + "/" + draft + "/activate", "{\"version\": 0}"), "LEASE_WITHOUT_TENANT");

        List<Number> tenantIds = JsonPath.read(body(post(LEASES + "/" + draft + "/parties",
                "{\"contactId\": %d, \"role\": \"TENANT\"}".formatted(ben))), "$.parties[?(@.role == 'TENANT')].id");
        long party = tenantIds.getFirst().longValue();
        assertThat(post(LEASES + "/" + draft + "/activate", "{\"version\": 0}")).hasStatusOk().bodyJson()
                .extractingPath("$.status").isEqualTo("ACTIVE");
        assertConflict(delete(LEASES + "/" + draft + "/parties/" + party + "?version=0"), "LEASE_WITHOUT_TENANT");
    }

    @Test
    void rentTermsFollowEachOtherWithinTheLeasePeriod() {
        long id = id(post(LEASES, lease(leaseStart, null, true, null, flat)));
        LocalDate increase = leaseStart.plusYears(1);

        assertThat(post(LEASES + "/" + id + "/rent-terms", term(increase, "AGREEMENT", "760.00"))).hasStatusOk()
                .bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.rentTerms[0].validTo").isEqualTo(
                            increase.minusDays(1).toString());
                    json.assertThat().extractingPath("$.rentTerms[1].validFrom").isEqualTo(increase.toString());
                    json.assertThat().extractingPath("$.rentTerms[1].total").isEqualTo(910.0);
                    json.assertThat().extractingPath("$.rentTerms[1].current").isEqualTo(true);
                });
        assertValidationError(post(LEASES + "/" + id + "/rent-terms", term(increase, "AGREEMENT", "770.00")),
                "validFrom", "Unique");
        assertValidationError(post(LEASES + "/" + id + "/rent-terms", term(leaseStart, "AGREEMENT", "770.00")),
                "validFrom", "WithinLeasePeriod");
        assertValidationError(post(LEASES + "/" + id + "/rent-terms", term(increase.plusDays(1), "INITIAL", "1")),
                "reason", "InitialRentTerm");
        assertValidationError(post(LEASES + "/" + id + "/rent-terms", """
                {"validFrom": "%s", "reason": "AGREEMENT", "components": [
                 {"type": "BASE_RENT", "amount": 700}, {"type": "BASE_RENT", "amount": 10}]}
                """.formatted(increase.plusMonths(1))), "components", "DuplicateComponent");

        long initial = ((Number) JsonPath.read(body(get(LEASES + "/" + id)), "$.rentTerms[0].id")).longValue();
        assertConflict(delete(LEASES + "/" + id + "/rent-terms/" + initial + "?version=0"), "INITIAL_RENT_TERM");

        // The end of the lease must not cut off a term; a new start moves the initial term and occupancy.
        // Activation changed the version of the lease from 0 to 1.
        assertValidationError(put(LEASES + "/" + id, update(leaseStart, increase.minusDays(1), 1)), "endDate",
                "RentTermsAfterEnd");
        LocalDate newStart = leaseStart.plusMonths(1);
        assertThat(put(LEASES + "/" + id, update(newStart, null, 1))).hasStatusOk().bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.rentTerms[0].validFrom").isEqualTo(newStart.toString());
            json.assertThat().extractingPath("$.occupancy[0].validFrom").isEqualTo(newStart.toString());
        });
        assertValidationError(put(LEASES + "/" + id, update(increase, null, 2)), "startDate", "RentTermsBeforeStart");
    }

    @Test
    void depositAboveThreeBaseRentsIsAWarningOnly() {
        long id = id(post(LEASES, lease(leaseStart, null, true, "2175.01", flat)));

        assertThat(get(LEASES + "/" + id)).bodyJson().extractingPath("$.depositAboveLimit").isEqualTo(true);
        assertThat(put(LEASES + "/" + id + "/deposit", """
                {"type": "SAVINGS_ACCOUNT", "amount": 2175.00, "institute": "Musterbank",
                 "accountIban": "DE89 3704 0044 0532 0130 00", "version": 0}
                """)).hasStatusOk().bodyJson().satisfies(json -> {
                    json.assertThat().extractingPath("$.depositAboveLimit").isEqualTo(false);
                    json.assertThat().extractingPath("$.deposit.accountIban").isEqualTo("DE89370400440532013000");
                });
    }

    @Test
    void referencedUnitsContactsAndLeasesWithDocumentsCannotBeDeleted() {
        // A draft: activated leases have charges (requirement 007) and cannot be deleted at all.
        long id = id(post(LEASES, lease(leaseStart, null, false, null, flat)));

        assertConflict(delete(PROPERTIES + "/" + propertyId + "/units/" + flat + "?version=0"), "UNIT_HAS_LEASES");
        assertConflict(delete(CONTACTS + "/" + anna + "?version=0"), "CONTACT_IN_USE");

        MockMultipartFile file = new MockMultipartFile("file", "Mietvertrag.pdf", "application/pdf",
                "%PDF-1.4 lease".getBytes(StandardCharsets.US_ASCII));
        long document = id(mvc.post().uri(LEASES + "/" + id + "/documents").header(HttpHeaders.AUTHORIZATION,
                bearer(manager)).multipart().file(file).param("category", "CONTRACT").exchange());
        assertThat(get(LEASES + "/" + id + "/documents")).bodyJson().extractingPath("$.items[0].leaseId")
                .isEqualTo((int) id);
        assertConflict(delete(LEASES + "/" + id + "?version=0"), "LEASE_IN_USE");

        assertThat(delete("/api/v1/documents/" + document + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(delete(LEASES + "/" + id + "?version=0")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(delete(PROPERTIES + "/" + propertyId + "/units/" + flat + "?version=0"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void leasesOfOtherOrganizationsAreNotFoundAndReadersCannotWrite() {
        long id = id(post(LEASES, lease(leaseStart, null, true, null, flat)));
        long otherTenant = database.createOrganization("Other " + UUID.randomUUID());
        TestUser stranger = database.createUser(otherTenant, "ADMIN");
        TestUser reader = database.createUser(tenant, "READONLY");

        assertThat(as(stranger, LEASES + "/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(as(stranger, LEASES + "?q=alt")).bodyJson().extractingPath("$.totalItems").isEqualTo(0);
        assertThat(mvc.post().uri(LEASES).header(HttpHeaders.AUTHORIZATION, bearer(stranger))
                .contentType(MediaType.APPLICATION_JSON).content(lease(leaseStart, null, false, null, flat)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(as(reader, LEASES + "/" + id)).hasStatusOk();
        assertThat(mvc.post().uri(LEASES + "/" + id + "/occupancy").header(HttpHeaders.AUTHORIZATION, bearer(reader))
                .contentType(MediaType.APPLICATION_JSON).content("{\"validFrom\": \"%s\", \"numberOfPersons\": 3}"
                        .formatted(today))).hasStatus(HttpStatus.FORBIDDEN);

        long otherProperty = createProperty("Birkenweg");
        assertValidationError(post(LEASES, lease(leaseStart, null, false, null, flat).replace(
                "\"propertyId\": " + propertyId, "\"propertyId\": " + otherProperty)), "unitIds", "UnitOfProperty");
    }

    @Test
    void leasesOfArchivedPropertiesAreReadOnly() {
        long id = id(post(LEASES, lease(leaseStart, null, true, null, flat)));
        int version = ((Number) JsonPath.read(body(get(PROPERTIES + "/" + propertyId)), "$.version")).intValue();
        assertThat(post(PROPERTIES + "/" + propertyId + "/archive", "{\"version\": " + version + "}")).hasStatusOk();

        assertConflict(post(LEASES + "/" + id + "/occupancy",
                "{\"validFrom\": \"%s\", \"numberOfPersons\": 3}".formatted(today)), "PROPERTY_ARCHIVED");
        assertThat(get(LEASES + "/" + id)).bodyJson().extractingPath("$.propertyArchived").isEqualTo(true);
    }

    private long createProperty(String name) {
        return id(post(PROPERTIES, """
                {"name": "%s", "address": {"street": "Lindenstraße", "houseNumber": "12",
                 "zipCode": "10969", "city": "Berlin"}}
                """.formatted(name)));
    }

    @Test
    void stepsOfASteppedRentAreEnteredWithTheLeaseAndCharged() {
        // Requirement 222, hand example: 800.00 base rent, 150.00 utility and 70.00 heating prepayment; steps to
        // 830.00 and 860.00 one and two years after the start. The months lie in the past so that they are charged.
        LocalDate start = LocalDate.of(2023, 3, 1);
        MvcTestResult created = post(LEASES, steppedLease(start, true, """
                [{"validFrom": "2024-03-01", "baseRent": 830.00}, {"validFrom": "2025-03-01", "baseRent": 860.00},
                 {"validFrom": "2026-03-01", "baseRent": 890.00}]
                """));
        long id = id(created);
        String json = body(created);
        // The third step on 1 Mar 2026 is accepted: 1 Mar 2025 + 1 year = 1 Mar 2026.
        assertThat(JsonPath.<List<String>>read(json, "$.rentTerms[*].reason")).containsExactly("INITIAL", "STEP",
                "STEP", "STEP");
        assertThat(JsonPath.<List<Double>>read(json, "$.rentTerms[*].total")).containsExactly(1020.0, 1050.0,
                1080.0, 1110.0);
        // Prepayments are taken over from the term in force the day before; the base rent line keeps its text.
        assertThat(JsonPath.<List<String>>read(json, "$.rentTerms[1].components[*].type")).containsExactlyInAnyOrder(
                "BASE_RENT", "UTILITY_PREPAYMENT", "HEATING_PREPAYMENT");
        assertThat(JsonPath.<String>read(json, "$.rentTerms[2].components[0].description"))
                .isEqualTo("Kaltmiete");

        // Feb 2024: 800.00 + 150.00 + 70.00; Mar 2024: 830.00 + 150.00 + 70.00; Mar 2025: 860.00 + 150.00 + 70.00.
        assertThat(rentCharged(id, LocalDate.of(2024, 2, 1))).isEqualByComparingTo("1020.00");
        assertThat(rentCharged(id, LocalDate.of(2024, 3, 1))).isEqualByComparingTo("1050.00");
        assertThat(rentCharged(id, LocalDate.of(2025, 3, 1))).isEqualByComparingTo("1080.00");
    }

    @Test
    void aStepLessThanOneYearAfterThePreviousTermIsRefusedAtItsRow() {
        LocalDate start = LocalDate.of(2023, 3, 1);
        // 1 Mar 2024 + 1 year = 1 Mar 2025, later than 1 Feb 2025.
        assertValidationError(post(LEASES, steppedLease(start, false, """
                [{"validFrom": "2024-03-01", "baseRent": 830.00}, {"validFrom": "2025-02-01", "baseRent": 860.00}]
                """)), "steps[1].validFrom", "OneYearUnchanged");
        // The start 1 Mar 2023 + 1 year = 1 Mar 2024, later than 1 Jan 2024.
        assertValidationError(post(LEASES, steppedLease(start, false, """
                [{"validFrom": "2024-01-01", "baseRent": 830.00}]
                """)), "steps[0].validFrom", "OneYearUnchanged");
        assertValidationError(post(LEASES, steppedLease(start, false, """
                [{"validFrom": "2023-03-01", "baseRent": 830.00}]
                """)), "steps[0].validFrom", "WithinLeasePeriod");
        // Steps need the rent type "stepped rent".
        assertValidationError(post(LEASES, steppedLease(start, false, """
                [{"validFrom": "2024-03-01", "baseRent": 830.00}]
                """).replace("STEPPED", "STANDARD")), "steps", "StepRequiresSteppedRent");
        assertThat(post(LEASES, steppedLease(start, false, """
                [{"validFrom": "2024-03-01", "baseRent": 0}]
                """))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void editingKeepsPastStepsAndChangesAddsAndDeletesFutureOnes() {
        LocalDate start = today.minusYears(2).withDayOfMonth(1);
        LocalDate past = start.plusYears(1);
        LocalDate first = start.plusYears(3);
        LocalDate second = start.plusYears(4);
        long id = id(post(LEASES, steppedLease(start, false, """
                [{"validFrom": "%s", "baseRent": 830.00}, {"validFrom": "%s", "baseRent": 860.00},
                 {"validFrom": "%s", "baseRent": 890.00}]
                """.formatted(past, first, second))));
        String lease = body(get(LEASES + "/" + id));
        int firstId = JsonPath.read(lease, "$.rentTerms[2].id");
        int pastId = JsonPath.read(lease, "$.rentTerms[1].id");

        // A step that already took effect cannot be changed here (decision 642).
        assertValidationError(put(LEASES + "/" + id, steppedUpdate(start, version(id), """
                [{"termId": %d, "version": 0, "validFrom": "%s", "baseRent": 835.00}]
                """.formatted(pastId, past))), "steps[0].validFrom", "StepNotInFuture");
        assertValidationError(put(LEASES + "/" + id, steppedUpdate(start, version(id), """
                [{"validFrom": "%s", "baseRent": 835.00}]
                """.formatted(today))), "steps[0].validFrom", "StepNotInFuture");
        // Eleven months after the previous step.
        assertValidationError(put(LEASES + "/" + id, steppedUpdate(start, version(id), """
                [{"termId": %d, "version": 0, "validFrom": "%s", "baseRent": 900.00},
                 {"validFrom": "%s", "baseRent": 950.00}]
                """.formatted(firstId, first.plusMonths(1), second))), "steps[1].validFrom", "OneYearUnchanged");
        // A changed step with an old version.
        assertThat(put(LEASES + "/" + id, steppedUpdate(start, version(id), """
                [{"termId": %d, "version": 7, "validFrom": "%s", "baseRent": 900.00}]
                """.formatted(firstId, first)))).hasStatus(HttpStatus.CONFLICT);

        // Change the first future step, drop the second, add a new one.
        String updated = body(put(LEASES + "/" + id, steppedUpdate(start, version(id), """
                [{"termId": %d, "version": 0, "validFrom": "%s", "baseRent": 900.00},
                 {"validFrom": "%s", "baseRent": 950.00}]
                """.formatted(firstId, first.plusMonths(1), start.plusYears(5)))));
        assertThat(JsonPath.<List<String>>read(updated, "$.rentTerms[*].validFrom")).containsExactly(
                start.toString(), past.toString(), first.plusMonths(1).toString(), start.plusYears(5).toString());
        assertThat(JsonPath.<List<Double>>read(updated, "$.rentTerms[*].total")).containsExactly(1020.0, 1050.0,
                1120.0, 1170.0);
        assertThat(JsonPath.<Integer>read(updated, "$.rentTerms[2].id")).isEqualTo(firstId);

        // Without steps in the request (other clients), the steps stay.
        String unchanged = body(put(LEASES + "/" + id, steppedUpdate(start, version(id), null)));
        assertThat(JsonPath.<List<String>>read(unchanged, "$.rentTerms[*].reason")).hasSize(4);
        // Changed away from stepped rent: the future steps are removed, the past one stays as rent history.
        String standard = body(put(LEASES + "/" + id, steppedUpdate(start, version(id), "[]")
                .replace("STEPPED", "STANDARD")));
        assertThat(JsonPath.<List<String>>read(standard, "$.rentTerms[*].validFrom")).containsExactly(
                start.toString(), past.toString());
    }

    private String steppedLease(LocalDate start, boolean activate, String steps) {
        return """
                {"propertyId": %d, "unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s",
                 "noticePeriodMonths": 3, "rentType": "STEPPED",
                 "parties": [{"contactId": %d, "role": "TENANT"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 800.00, "description": "Kaltmiete"},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 150.00},
                                    {"type": "HEATING_PREPAYMENT", "amount": 70.00}],
                 "steps": %s, "activate": %s}
                """.formatted(propertyId, flat, start, anna, steps, activate);
    }

    private String steppedUpdate(LocalDate start, int version, String steps) {
        return """
                {"unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "rentType": "STEPPED",
                 "steps": %s, "version": %d}
                """.formatted(flat, start, steps == null ? "null" : steps, version);
    }

    private int version(long leaseId) {
        return JsonPath.read(body(get(LEASES + "/" + leaseId)), "$.version");
    }

    private BigDecimal rentCharged(long leaseId, LocalDate month) {
        return database.asOwner().select(DSL.sum(CHARGE.AMOUNT)).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.PERIOD_FROM.eq(month), CHARGE.TYPE.eq("RENT"))
                .fetchSingle().value1();
    }

    private String lease(LocalDate start, LocalDate end, boolean activate, String deposit, long... units) {
        StringBuilder unitIds = new StringBuilder();
        for (long unit : units) {
            unitIds.append(unitIds.isEmpty() ? "" : ", ").append(unit);
        }
        return """
                {"propertyId": %d, "unitIds": [%s], "usage": "RESIDENTIAL", "startDate": "%s", "endDate": %s,
                 "noticePeriodMonths": 3, "rentType": "STANDARD",
                 "parties": [{"contactId": %d, "role": "TENANT"}, {"contactId": %d, "role": "GUARANTOR"}],
                 "rentComponents": [{"type": "BASE_RENT", "amount": 725.00},
                                    {"type": "UTILITY_PREPAYMENT", "amount": 150.00},
                                    {"type": "PARKING", "amount": 60.00},
                                    {"type": "OTHER", "amount": 75.00, "description": "Einbauküche"}],
                 "deposit": %s, "numberOfPersons": 2, "activate": %s}
                """.formatted(propertyId, unitIds, start, end == null ? "null" : "\"" + end + "\"", anna, ben,
                deposit == null ? "null" : "{\"type\": \"CASH\", \"amount\": " + deposit + "}", activate);
    }

    private String update(LocalDate start, LocalDate end, int version) {
        return """
                {"unitIds": [%d], "usage": "RESIDENTIAL", "startDate": "%s", "endDate": %s, "rentType": "STANDARD",
                 "version": %d}
                """.formatted(flat, start, end == null ? "null" : "\"" + end + "\"", version);
    }

    private static String term(LocalDate from, String reason, String baseRent) {
        return """
                {"validFrom": "%s", "reason": "%s", "components": [
                 {"type": "BASE_RENT", "amount": %s}, {"type": "UTILITY_PREPAYMENT", "amount": 150.00}]}
                """.formatted(from, reason, baseRent);
    }

    private static void assertValidationError(MvcTestResult result, String field, String code) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.errors[0].field").isEqualTo(field);
            json.assertThat().extractingPath("$.errors[0].code").isEqualTo(code);
        });
    }

    private static void assertConflict(MvcTestResult result, String code) {
        assertThat(result).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    private MvcTestResult get(String uri) {
        return as(manager, uri);
    }

    private MvcTestResult as(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(String uri, String json) {
        return mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult put(String uri, String json) {
        return mvc.put().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private MvcTestResult delete(String uri) {
        return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(manager)).exchange();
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
