package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * DATEV export through the REST API (requirement 024): client, account mapping, preview with missing accounts,
 * export with stable personal accounts, repeat-export warning, permissions. Facts are written directly.
 */
@IntegrationTest
class DatevIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private DSLContext owner;
    private long tenant;
    private TestUser accountant;
    private TestUser manager;
    private long property;
    private long bank;
    private long costType;

    @BeforeEach
    void marchWithRentPaymentBillAndUnknownPayment() {
        owner = database.asOwner();
        tenant = database.createOrganization("DATEV " + UUID.randomUUID());
        accountant = database.createUser(tenant, "ACCOUNTANT");
        manager = database.createUser(tenant, "MANAGER");
        property = owner.insertInto(PROPERTY).set(PROPERTY.TENANT_ID, tenant).set(PROPERTY.NAME, "Lindenhof")
                .set(PROPERTY.STREET, "Lindenstraße").set(PROPERTY.HOUSE_NUMBER, "12")
                .set(PROPERTY.ZIP_CODE, "10969").set(PROPERTY.CITY, "Berlin")
                .returning(PROPERTY.ID).fetchSingle(PROPERTY.ID);
        owner.insertInto(BUILDING).set(BUILDING.TENANT_ID, tenant).set(BUILDING.PROPERTY_ID, property)
                .set(BUILDING.NAME, "Lindenhof").execute();
        long lease = owner.insertInto(LEASE).set(LEASE.TENANT_ID, tenant).set(LEASE.PROPERTY_ID, property)
                .set(LEASE.REFERENCE, "M-000003").set(LEASE.USAGE, "RESIDENTIAL")
                .set(LEASE.START_DATE, LocalDate.of(2026, 1, 1)).set(LEASE.RENT_TYPE, "STANDARD")
                .set(LEASE.ACTIVATED_AT, OffsetDateTime.now()).returning(LEASE.ID).fetchSingle(LEASE.ID);
        bank = owner.insertInto(MANAGED_BANK_ACCOUNT).set(MANAGED_BANK_ACCOUNT.TENANT_ID, tenant)
                .set(MANAGED_BANK_ACCOUNT.NAME, "Mietkonto").set(MANAGED_BANK_ACCOUNT.IBAN, "DE02120300000000202051")
                .returning(MANAGED_BANK_ACCOUNT.ID).fetchSingle(MANAGED_BANK_ACCOUNT.ID);
        for (String[] c : new String[][] {{"BASE_RENT", "800.00"}, {"UTILITY_PREPAYMENT", "200.00"}}) {
            owner.insertInto(CHARGE).set(CHARGE.TENANT_ID, tenant).set(CHARGE.LEASE_ID, lease)
                    .set(CHARGE.TYPE, "RENT").set(CHARGE.RENT_COMPONENT_TYPE, c[0]).set(CHARGE.ORIGIN, "GENERATED")
                    .set(CHARGE.PERIOD_FROM, LocalDate.of(2027, 3, 1)).set(CHARGE.PERIOD_TO, LocalDate.of(2027, 3, 31))
                    .set(CHARGE.AMOUNT, new BigDecimal(c[1])).set(CHARGE.DUE_DATE, LocalDate.of(2027, 3, 3)).execute();
        }
        payment("IN", "1000.00", LocalDate.of(2027, 3, 4), lease, "DEMO-IN-1");
        payment("IN", "70.00", LocalDate.of(2027, 3, 6), null, "UNKNOWN-1");
        long paid = payment("OUT", "238.00", LocalDate.of(2027, 3, 31), null, "OUT-1");
        long vendor = owner.insertInto(CONTACT).set(CONTACT.TENANT_ID, tenant).set(CONTACT.KIND, "COMPANY")
                .set(CONTACT.COMPANY_NAME, "Hausmeisterservice Schmidt GmbH").returning(CONTACT.ID)
                .fetchSingle(CONTACT.ID);
        costType = owner.insertInto(COST_TYPE).set(COST_TYPE.TENANT_ID, tenant).set(COST_TYPE.CODE, "CARETAKER")
                .set(COST_TYPE.NAME, "Hauswart").set(COST_TYPE.APPORTIONABLE_BY_DEFAULT, true)
                .set(COST_TYPE.DEFAULT_ALLOCATION_KEY, "AREA").set(COST_TYPE.EXPENSE_GROUP, "OPERATING")
                .set(COST_TYPE.TAX_CATEGORY, "OPERATING_COSTS").returning(COST_TYPE.ID).fetchSingle(COST_TYPE.ID);
        owner.insertInto(BILL).set(BILL.TENANT_ID, tenant).set(BILL.PROPERTY_ID, property)
                .set(BILL.COST_TYPE_ID, costType).set(BILL.VENDOR_CONTACT_ID, vendor)
                .set(BILL.INVOICE_NUMBER, "R-2027/031").set(BILL.INVOICE_DATE, LocalDate.of(2027, 3, 31))
                .set(BILL.GROSS_AMOUNT, new BigDecimal("238.00")).set(BILL.APPORTIONABLE_AMOUNT, new BigDecimal("238.00"))
                .set(BILL.PAYMENT_ID, paid).set(BILL.PAID_DATE, LocalDate.of(2027, 3, 31)).execute();
    }

    @Test
    void exportWithMappingPersonalAccountsAndRepeatWarning() throws IOException {
        long client = id(post(accountant, "/api/v1/datev/clients", """
                {"name": "Lindenhof", "consultantNumber": 1001, "clientNumber": 4711, "chartOfAccounts": "SKR04",
                 "accountLength": 4, "fiscalYearStartMonth": 1, "debtorRangeStart": 10000,
                 "creditorRangeStart": 70000, "propertyIds": []}
                """));
        String march = "?from=2027-03-01&to=2027-03-31";
        assertThat(get(accountant, "/api/v1/datev/clients/" + client + "/preview" + march)).hasStatusOk().bodyJson()
                .extractingPath("$.missing.length()").isEqualTo(4);
        assertThat(post(accountant, "/api/v1/datev/clients/" + client + "/exports",
                "{\"from\": \"2027-03-01\", \"to\": \"2027-03-31\"}")).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("DATEV_MAPPING_MISSING");

        assertThat(put(accountant, "/api/v1/datev/clients/" + client + "/accounts", """
                [{"kind": "RENT_COMPONENT", "key": "BASE_RENT", "accountNumber": 4105},
                 {"kind": "RENT_COMPONENT", "key": "UTILITY_PREPAYMENT", "accountNumber": 4106},
                 {"kind": "COST_TYPE", "key": "%d", "accountNumber": 6350},
                 {"kind": "BANK_ACCOUNT", "key": "%d", "accountNumber": 1800},
                 {"kind": "CLEARING_UNASSIGNED", "key": "", "accountNumber": 1360},
                 {"kind": "CLEARING_OTHER", "key": "", "accountNumber": 1361}]
                """.formatted(costType, bank))).hasStatusOk();
        assertThat(get(accountant, "/api/v1/datev/clients/" + client + "/preview" + march)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.missing.length()").isEqualTo(0);
                    json.assertThat().extractingPath("$.postingCount").isEqualTo(6);
                    json.assertThat().extractingPath("$.totalAmount").isEqualTo(2546.0);
                    json.assertThat().extractingPath("$.newDebtors").isEqualTo(1);
                    json.assertThat().extractingPath("$.newCreditors").isEqualTo(1);
                    json.assertThat().extractingPath("$.warnings.length()").isEqualTo(0);
                });

        Map<String, String> files = unzip(post(accountant, "/api/v1/datev/clients/" + client + "/exports",
                "{\"from\": \"2027-03-01\", \"to\": \"2027-03-31\"}"));
        String postings = files.get("EXTF_Buchungsstapel.csv");
        String[] lines = postings.split("\r\n");
        assertThat(lines[0]).startsWith("\"EXTF\";700;21;\"Buchungsstapel\";13;")
                .contains(";1001;4711;20270101;4;20270301;20270331;\"Hausverwaltung 03/2027\";");
        assertThat(lines).hasSize(8);
        assertThat(postings)
                .contains("800,00;\"S\";\"EUR\";;;;10000;4105;;0303;\"M-000003-202703\";;;\"Nettokaltmiete 03/2027 M-000003\";")
                .contains("1000,00;\"S\";\"EUR\";;;;1800;10000;;0403;\"DEMO-IN-1\";")
                .contains("70,00;\"S\";\"EUR\";;;;1800;1360;;0603;")
                .contains("238,00;\"S\";\"EUR\";;;;6350;70000;;3103;\"R-2027/031\";")
                .contains("238,00;\"S\";\"EUR\";;;;70000;1800;;3103;");
        String masterData = files.get("EXTF_Debitoren_Kreditoren.csv");
        assertThat(masterData).contains("\"Debitoren/Kreditoren\";5;")
                .contains("10000;;;;;\"M-000003\";\"0\";\"M-000003\"")
                .contains("70000;\"Hausmeisterservice Schmidt GmbH\";;;;;\"2\";");

        // A second export of March warns; the personal accounts stay the same.
        assertThat(get(accountant, "/api/v1/datev/clients/" + client + "/preview" + march)).bodyJson()
                .satisfies(json -> {
                    json.assertThat().extractingPath("$.warnings[0].code").isEqualTo("ALREADY_EXPORTED");
                    json.assertThat().extractingPath("$.newDebtors").isEqualTo(0);
                });
        assertThat(get(accountant, "/api/v1/datev/clients/" + client + "/exports")).bodyJson()
                .extractingPath("$[0].postingCount").isEqualTo(6);
    }

    @Test
    void periodsPropertiesAndPermissions() {
        assertThat(get(manager, "/api/v1/datev/clients")).hasStatus(HttpStatus.FORBIDDEN);
        String body = """
                {"name": "%s", "consultantNumber": 1001, "clientNumber": %d, "chartOfAccounts": "SKR03",
                 "accountLength": 4, "fiscalYearStartMonth": 7, "debtorRangeStart": 10000,
                 "creditorRangeStart": 70000, "propertyIds": [%d]}
                """;
        long client = id(post(accountant, "/api/v1/datev/clients", body.formatted("A", 1, property)));
        assertThat(post(accountant, "/api/v1/datev/clients", body.formatted("B", 2, property)))
                .hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.code").isEqualTo("DATEV_PROPERTY_TAKEN");
        // The fiscal year starts in July: June and July belong to different years.
        assertThat(get(accountant, "/api/v1/datev/clients/" + client + "/preview?from=2027-06-01&to=2027-07-31"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(accountant, "/api/v1/datev/clients/" + client + "/preview?from=2027-07-01&to=2028-06-30"))
                .hasStatusOk();
    }

    private long payment(String direction, String amount, LocalDate date, Long lease, String reference) {
        return owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant).set(PAYMENT.BANK_ACCOUNT_ID, bank)
                .set(PAYMENT.BOOKING_DATE, date).set(PAYMENT.AMOUNT, new BigDecimal(amount))
                .set(PAYMENT.DIRECTION, direction).set(PAYMENT.SOURCE, "BANK_IMPORT").set(PAYMENT.STATUS, "ALLOCATED")
                .set(PAYMENT.LEASE_ID, lease).set(PAYMENT.BANK_REFERENCE, reference)
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
    }

    private static Map<String, String> unzip(MvcTestResult result) throws IOException {
        assertThat(result).hasStatusOk().hasContentType("application/zip");
        Map<String, String> files = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(
                result.getResponse().getContentAsByteArray()))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), new String(zip.readAllBytes(), DatevWriter.ENCODING));
            }
        }
        return files;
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
        try {
            return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
