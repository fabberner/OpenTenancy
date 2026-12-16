package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT_PROPERTY;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.opentenancy.TestDatabase.TestUser;
import org.opentenancy.TestJwtConfiguration.TestTokens;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.GoldenText;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
 * Owner statements through the REST API (requirement 023): cash-basis selection of payments, bills and payouts, the
 * management fee, finalizing in order, the balance carried forward and corrections of finalized periods, letters and
 * permissions. Facts are written directly into the database.
 */
@IntegrationTest
class OwnerStatementIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private TestDatabase database;

    @Autowired
    private TestTokens tokens;

    private DSLContext owner;
    private long tenant;
    private String organization;
    private TestUser accountant;
    private TestUser clerk;
    private TestUser reader;
    private long property;
    private long lease;
    private long anna;
    private long bert;

    @BeforeEach
    void propertyWithTwoOwnersAndOneLetFlat() {
        owner = database.asOwner();
        organization = "Owners " + UUID.randomUUID();
        tenant = database.createOrganization(organization);
        accountant = database.createUser(tenant, "ACCOUNTANT");
        clerk = database.createUser(tenant, "CLERK");
        reader = database.createUser(tenant, "READONLY");
        property = owner.insertInto(PROPERTY).set(PROPERTY.TENANT_ID, tenant).set(PROPERTY.NAME, "Lindenhof")
                .set(PROPERTY.STREET, "Lindenstraße").set(PROPERTY.HOUSE_NUMBER, "12")
                .set(PROPERTY.ZIP_CODE, "10969").set(PROPERTY.CITY, "Berlin")
                .returning(PROPERTY.ID).fetchSingle(PROPERTY.ID);
        long building = owner.insertInto(BUILDING).set(BUILDING.TENANT_ID, tenant)
                .set(BUILDING.PROPERTY_ID, property).set(BUILDING.NAME, "Lindenhof")
                .returning(BUILDING.ID).fetchSingle(BUILDING.ID);
        long flat = unit(building, "WE 01");
        unit(building, "WE 02");
        anna = person("Anna", "Alpha", "anna.alpha@example.com");
        bert = person("Bert", "Beta", null);
        for (long contact : new long[] {anna, bert}) {
            owner.insertInto(OWNERSHIP).set(OWNERSHIP.TENANT_ID, tenant).set(OWNERSHIP.PROPERTY_ID, property)
                    .set(OWNERSHIP.OWNER_CONTACT_ID, contact).set(OWNERSHIP.SHARE_NUMERATOR, 1)
                    .set(OWNERSHIP.SHARE_DENOMINATOR, 2).execute();
        }
        lease = owner.insertInto(LEASE).set(LEASE.TENANT_ID, tenant).set(LEASE.PROPERTY_ID, property)
                .set(LEASE.REFERENCE, "M-T1").set(LEASE.USAGE, "RESIDENTIAL")
                .set(LEASE.START_DATE, LocalDate.of(2026, 1, 1)).set(LEASE.RENT_TYPE, "STANDARD")
                .set(LEASE.ACTIVATED_AT, OffsetDateTime.now()).returning(LEASE.ID).fetchSingle(LEASE.ID);
        owner.insertInto(LEASE_UNIT).set(LEASE_UNIT.TENANT_ID, tenant).set(LEASE_UNIT.LEASE_ID, lease)
                .set(LEASE_UNIT.UNIT_ID, flat).execute();
        // January to March 2027: 800.00 base rent and 200.00 prepayment, paid on the 3rd.
        for (int month = 1; month <= 3; month++) {
            LocalDate first = LocalDate.of(2027, month, 1);
            long base = charge("RENT", "BASE_RENT", first, "800.00");
            long prepayment = charge("RENT", "UTILITY_PREPAYMENT", first, "200.00");
            long payment = payment(first.withDayOfMonth(3), "1000.00");
            allocate(payment, base, "800.00");
            allocate(payment, prepayment, "200.00");
        }
        // The deposit is trust money, not income.
        allocate(payment(LocalDate.of(2027, 1, 5), "2400.00"),
                charge("DEPOSIT", null, LocalDate.of(2027, 1, 1), "2400.00"), "2400.00");
        long insurance = owner.insertInto(COST_TYPE).set(COST_TYPE.TENANT_ID, tenant)
                .set(COST_TYPE.CODE, "BUILDING_INSURANCE").set(COST_TYPE.NAME, "Gebäudeversicherung")
                .set(COST_TYPE.APPORTIONABLE_BY_DEFAULT, true).set(COST_TYPE.DEFAULT_ALLOCATION_KEY, "AREA")
                .set(COST_TYPE.EXPENSE_GROUP, "OPERATING").set(COST_TYPE.TAX_CATEGORY, "INSURANCE")
                .returning(COST_TYPE.ID).fetchSingle(COST_TYPE.ID);
        owner.insertInto(BILL).set(BILL.TENANT_ID, tenant).set(BILL.PROPERTY_ID, property)
                .set(BILL.COST_TYPE_ID, insurance).set(BILL.INVOICE_DATE, LocalDate.of(2027, 1, 2))
                .set(BILL.PAID_DATE, LocalDate.of(2027, 1, 15)).set(BILL.GROSS_AMOUNT, new BigDecimal("1190.00"))
                .set(BILL.APPORTIONABLE_AMOUNT, new BigDecimal("1190.00")).execute();
    }

    @Test
    void quarterWithPayoutFeeAndCorrectionInTheNextQuarter() throws IOException {
        long payout = owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant)
                .set(PAYMENT.BOOKING_DATE, LocalDate.of(2027, 3, 31)).set(PAYMENT.AMOUNT, new BigDecimal("1500.00"))
                .set(PAYMENT.DIRECTION, "OUT").set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "OPEN")
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
        assertThat(post(accountant, "/api/v1/properties/" + property + "/owner-payouts",
                "{\"paymentId\": %d, \"ownerContactId\": %d}".formatted(payout, anna)))
                .hasStatus(HttpStatus.CREATED);
        assertThat(put(accountant, "/api/v1/properties/" + property + "/management-fees",
                "{\"unitType\": \"APARTMENT\", \"monthlyNetAmount\": 25.00, \"validFrom\": \"2020-01-01\"}"))
                .hasStatusOk();

        // A clerk prepares, the accountant finalizes.
        long first = id(post(clerk, "/api/v1/owner-statements",
                "{\"propertyId\": %d, \"periodFrom\": \"2027-01-01\", \"periodTo\": \"2027-03-31\"}"
                        .formatted(property)));
        // A: 1,500.00 income, 595.00 insurance, 75.00 + 14.25 fee for 2 flats × 3 months, 1,500.00 payout.
        assertThat(get(reader, "/api/v1/owner-statements/" + first + "/shares")).bodyJson().satisfies(json -> {
            json.assertThat().extractingPath("$.length()").isEqualTo(2);
            json.assertThat().extractingPath("$[0].ownerName").isEqualTo("Alpha, Anna");
            json.assertThat().extractingPath("$[0].income").isEqualTo(1500.0);
            json.assertThat().extractingPath("$[0].expenses").isEqualTo(595.0);
            json.assertThat().extractingPath("$[0].managementFee").isEqualTo(75.0);
            json.assertThat().extractingPath("$[0].managementFeeVat").isEqualTo(14.25);
            json.assertThat().extractingPath("$[0].payouts").isEqualTo(1500.0);
            json.assertThat().extractingPath("$[0].closingBalance").isEqualTo(-684.25);
            json.assertThat().extractingPath("$[1].closingBalance").isEqualTo(815.75);
        });
        assertThat(post(clerk, "/api/v1/owner-statements/" + first + "/finalization", "{\"version\": 1}"))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(post(accountant, "/api/v1/owner-statements/" + first + "/finalization", "{\"version\": 1}"))
                .hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("FINAL");
        assertThat(post(accountant, "/api/v1/owner-statements/" + first + "/calculation", null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(post(clerk, "/api/v1/owner-statements",
                "{\"propertyId\": %d, \"periodFrom\": \"2027-03-01\", \"periodTo\": \"2027-05-31\"}"
                        .formatted(property))).hasStatus(HttpStatus.CONFLICT).bodyJson()
                .extractingPath("$.code").isEqualTo("OWNER_STATEMENT_OVERLAP");

        // A payment of 300.00 dated March is imported after finalizing: a correction in the second quarter.
        payment(LocalDate.of(2027, 3, 20), "300.00");
        long second = id(post(clerk, "/api/v1/owner-statements",
                "{\"propertyId\": %d, \"periodFrom\": \"2027-04-01\", \"periodTo\": \"2027-06-30\"}"
                        .formatted(property)));
        var shares = assertThat(get(reader, "/api/v1/owner-statements/" + second + "/shares")).bodyJson();
        shares.extractingPath("$[0].openingBalance").isEqualTo(-684.25);
        shares.extractingPath("$[0].corrections").isEqualTo(150.0);
        shares.extractingPath("$[0].closingBalance").isEqualTo(-623.5);
        shares.extractingPath("$[1].closingBalance").isEqualTo(876.5);

        // Letter with owner report, stored with the owner; email to Anna.
        long annaShare = ((Number) JsonPath.read(body(get(reader, "/api/v1/owner-statements/" + first + "/shares")),
                "$[0].id")).longValue();
        MvcTestResult letterPdf = get(reader, "/api/v1/owner-statements/" + first + "/shares/" + annaShare + "/letter");
        String letter = text(letterPdf);
        // Requirement 217, L38: the text of the owner statement stays as it is.
        GoldenText.assertMatches(DocumentType.OWNER_STATEMENT, "de", letterPdf.getResponse().getContentAsByteArray(),
                GoldenText.values(Map.of("organization", organization),
                        GoldenText.dates("today", LocalDate.now(ZoneId.of("Europe/Berlin")))));
        assertThat(letter).contains("Eigentümerabrechnung", "Fehlbetrag zu Ihren Lasten 684,25 €",
                "Gebäudeversicherung", "Objektbericht", "M-T1", "WE 02");
        assertThat(owner.fetchCount(DOCUMENT, DOCUMENT.CONTACT_ID.eq(anna))).isEqualTo(1);
        assertThat(post(accountant, "/api/v1/owner-statements/" + first + "/shares/" + annaShare + "/email", null))
                .hasStatusOk().bodyJson().extractingPath("$.sentDate").isNotNull();
        assertThat(owner.fetchCount(OUTGOING_EMAIL, OUTGOING_EMAIL.SOURCE.eq("OWNER_STATEMENT"),
                OUTGOING_EMAIL.CONTACT_ID.eq(anna))).isEqualTo(1);

        // Other organizations see nothing.
        TestUser stranger = database.createUser(database.createOrganization("Other " + UUID.randomUUID()), "ADMIN");
        assertThat(get(stranger, "/api/v1/owner-statements/" + first)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void payoutCandidatesAreThePaymentsOfThePropertyOrOfNoProperty() {
        long other = owner.insertInto(PROPERTY).set(PROPERTY.TENANT_ID, tenant).set(PROPERTY.NAME, "Birkenhof")
                .set(PROPERTY.STREET, "Birkenweg").set(PROPERTY.HOUSE_NUMBER, "1").set(PROPERTY.ZIP_CODE, "10969")
                .set(PROPERTY.CITY, "Berlin").returning(PROPERTY.ID).fetchSingle(PROPERTY.ID);
        long ownAccount = account("Lindenhof", "DE02120300000000202051", property);
        long otherAccount = account("Birkenhof", "DE02500105170137075030", other);
        long managementAccount = account("Verwaltung", "DE89370400440532013000", null);
        long fromOwn = outgoing(ownAccount, "100.00");
        long fromManagement = outgoing(managementAccount, "200.00");
        long withoutAccount = outgoing(null, "300.00");
        outgoing(otherAccount, "400.00");

        var result = get(accountant, "/api/v1/properties/" + property + "/owner-payout-candidates");
        assertThat(result).hasStatusOk().bodyJson().extractingPath("$[*].paymentId").asArray()
                .containsExactlyInAnyOrder((int) fromOwn, (int) fromManagement, (int) withoutAccount);
    }

    /**
     * Requirement 213 (L2), statement Q1 2027 of Lindenhof: an open incoming payment of 450.00 on 15.02.2027 on the
     * Lindenhof account and a bill of 20.03.2027 over 238.00 without payment are listed; the figures stay (Anna's
     * income 1,500.00, expenses 595.00). Not listed: 99.00 open on an account of another property only, a payment
     * after the period, a bill invoiced after it and a void bill. For a WEG property only bills of single units.
     */
    @Test
    void openPaymentsAndUnpaidBillsAreListedInTheCheck() {
        long other = owner.insertInto(PROPERTY).set(PROPERTY.TENANT_ID, tenant).set(PROPERTY.NAME, "Birkenhof")
                .set(PROPERTY.STREET, "Birkenweg").set(PROPERTY.HOUSE_NUMBER, "1").set(PROPERTY.ZIP_CODE, "10969")
                .set(PROPERTY.CITY, "Berlin").returning(PROPERTY.ID).fetchSingle(PROPERTY.ID);
        long ownAccount = account("Lindenhof", "DE02120300000000202051", property);
        long otherAccount = account("Birkenhof", "DE02500105170137075030", other);
        openPayment(ownAccount, LocalDate.of(2027, 2, 15), "450.00", "IN");
        openPayment(otherAccount, LocalDate.of(2027, 2, 16), "99.00", "IN");
        openPayment(ownAccount, LocalDate.of(2027, 4, 1), "70.00", "OUT");
        long costType = owner.select(BILL.COST_TYPE_ID).from(BILL).where(BILL.PROPERTY_ID.eq(property)).limit(1)
                .fetchSingle(BILL.COST_TYPE_ID);
        long unpaid = bill(costType, LocalDate.of(2027, 3, 20), "238.00", "RECORDED", null);
        bill(costType, LocalDate.of(2027, 4, 2), "119.00", "RECORDED", null);
        bill(costType, LocalDate.of(2027, 2, 2), "50.00", "VOID", null);

        long statement = id(post(clerk, "/api/v1/owner-statements",
                "{\"propertyId\": %d, \"periodFrom\": \"2027-01-01\", \"periodTo\": \"2027-03-31\"}"
                        .formatted(property)));

        String json = body(get(reader, "/api/v1/owner-statements/" + statement));
        assertThat(JsonPath.<java.util.List<String>>read(json, "$.warnings[*].code"))
                .containsExactly("OPEN_PAYMENT", "UNPAID_BILL");
        assertThat(JsonPath.<String>read(json, "$.warnings[0].params.date")).isEqualTo("2027-02-15");
        assertThat(JsonPath.<String>read(json, "$.warnings[0].params.amount")).isEqualTo("450.00");
        assertThat(JsonPath.<String>read(json, "$.warnings[0].params.direction")).isEqualTo("IN");
        assertThat(JsonPath.<String>read(json, "$.warnings[1].params.date")).isEqualTo("2027-03-20");
        assertThat(JsonPath.<String>read(json, "$.warnings[1].params.amount")).isEqualTo("238.00");
        assertThat(JsonPath.<String>read(json, "$.warnings[1].params.billId")).isEqualTo(String.valueOf(unpaid));
        assertThat(get(reader, "/api/v1/owner-statements/" + statement + "/shares")).bodyJson().satisfies(shares -> {
            shares.assertThat().extractingPath("$[0].income").isEqualTo(1500.0);
            shares.assertThat().extractingPath("$[0].expenses").isEqualTo(595.0);
        });

        // A WEG property: the community's bills reach the owners through the house money, only unit bills count.
        owner.insertInto(COMMUNITY).set(COMMUNITY.TENANT_ID, tenant).set(COMMUNITY.PROPERTY_ID, property)
                .set(COMMUNITY.NAME, "WEG Lindenhof").set(COMMUNITY.TOTAL_SHARES, new BigDecimal("1000")).execute();
        long flat = owner.select(LEASE_UNIT.UNIT_ID).from(LEASE_UNIT).where(LEASE_UNIT.LEASE_ID.eq(lease))
                .fetchSingle(LEASE_UNIT.UNIT_ID);
        long unitBill = bill(costType, LocalDate.of(2027, 3, 1), "80.00", "RECORDED", flat);
        String weg = body(post(clerk, "/api/v1/owner-statements/" + statement + "/calculation", null));
        assertThat(JsonPath.<java.util.List<String>>read(weg, "$.warnings[?(@.code == 'UNPAID_BILL')].params.billId"))
                .containsExactly(String.valueOf(unitBill));
    }

    private void openPayment(long account, LocalDate date, String amount, String direction) {
        owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant).set(PAYMENT.BANK_ACCOUNT_ID, account)
                .set(PAYMENT.BOOKING_DATE, date).set(PAYMENT.AMOUNT, new BigDecimal(amount))
                .set(PAYMENT.DIRECTION, direction).set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "OPEN")
                .execute();
    }

    private long bill(long costType, LocalDate invoiced, String amount, String status, Long unitId) {
        return owner.insertInto(BILL).set(BILL.TENANT_ID, tenant).set(BILL.PROPERTY_ID, property)
                .set(BILL.COST_TYPE_ID, costType).set(BILL.INVOICE_DATE, invoiced).set(BILL.UNIT_ID, unitId)
                .set(BILL.GROSS_AMOUNT, new BigDecimal(amount)).set(BILL.APPORTIONABLE_AMOUNT, new BigDecimal(amount))
                .set(BILL.STATUS, status).returning(BILL.ID).fetchSingle(BILL.ID);
    }

    private long account(String name, String iban, Long servedProperty) {
        long id = owner.insertInto(MANAGED_BANK_ACCOUNT).set(MANAGED_BANK_ACCOUNT.TENANT_ID, tenant)
                .set(MANAGED_BANK_ACCOUNT.NAME, name).set(MANAGED_BANK_ACCOUNT.IBAN, iban)
                .returning(MANAGED_BANK_ACCOUNT.ID).fetchSingle(MANAGED_BANK_ACCOUNT.ID);
        if (servedProperty != null) {
            owner.insertInto(MANAGED_BANK_ACCOUNT_PROPERTY).set(MANAGED_BANK_ACCOUNT_PROPERTY.TENANT_ID, tenant)
                    .set(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID, id)
                    .set(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID, servedProperty).execute();
        }
        return id;
    }

    private long outgoing(Long account, String amount) {
        return owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant).set(PAYMENT.BANK_ACCOUNT_ID, account)
                .set(PAYMENT.BOOKING_DATE, LocalDate.of(2027, 3, 31)).set(PAYMENT.AMOUNT, new BigDecimal(amount))
                .set(PAYMENT.DIRECTION, "OUT").set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "OPEN")
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
    }

    @Test
    void periodsAreWholeMonthsAndDraftsCanBeDeleted() {
        assertThat(post(clerk, "/api/v1/owner-statements",
                "{\"propertyId\": %d, \"periodFrom\": \"2027-01-02\", \"periodTo\": \"2027-03-31\"}"
                        .formatted(property))).hasStatus(HttpStatus.BAD_REQUEST);
        long draft = id(post(clerk, "/api/v1/owner-statements",
                "{\"propertyId\": %d, \"periodFrom\": \"2027-01-01\", \"periodTo\": \"2027-01-31\"}"
                        .formatted(property)));
        assertThat(get(reader, "/api/v1/owner-statements/" + draft + "/shares/0/letter"))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(mvc.delete().uri("/api/v1/owner-statements/" + draft + "?version=1")
                .header(HttpHeaders.AUTHORIZATION, bearer(clerk))).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get(reader, "/api/v1/owner-statements?propertyId=" + property)).bodyJson()
                .extractingPath("$.length()").isEqualTo(0);
    }

    private long unit(long building, String name) {
        return owner.insertInto(UNIT).set(UNIT.TENANT_ID, tenant).set(UNIT.BUILDING_ID, building)
                .set(UNIT.TYPE, "APARTMENT").set(UNIT.NAME, name).set(UNIT.AREA_SQM, new BigDecimal("50"))
                .returning(UNIT.ID).fetchSingle(UNIT.ID);
    }

    private long person(String firstName, String lastName, String email) {
        return owner.insertInto(CONTACT).set(CONTACT.TENANT_ID, tenant).set(CONTACT.KIND, "PERSON")
                .set(CONTACT.FIRST_NAME, firstName).set(CONTACT.LAST_NAME, lastName).set(CONTACT.EMAIL, email)
                .returning(CONTACT.ID).fetchSingle(CONTACT.ID);
    }

    private long charge(String type, String component, LocalDate month, String amount) {
        return owner.insertInto(CHARGE).set(CHARGE.TENANT_ID, tenant).set(CHARGE.LEASE_ID, lease)
                .set(CHARGE.TYPE, type).set(CHARGE.RENT_COMPONENT_TYPE, component).set(CHARGE.ORIGIN, "GENERATED")
                .set(CHARGE.PERIOD_FROM, month).set(CHARGE.PERIOD_TO, month.plusMonths(1).minusDays(1))
                .set(CHARGE.AMOUNT, new BigDecimal(amount)).set(CHARGE.DUE_DATE, month.withDayOfMonth(3))
                .returning(CHARGE.ID).fetchSingle(CHARGE.ID);
    }

    private long payment(LocalDate date, String amount) {
        return owner.insertInto(PAYMENT).set(PAYMENT.TENANT_ID, tenant).set(PAYMENT.BOOKING_DATE, date)
                .set(PAYMENT.AMOUNT, new BigDecimal(amount)).set(PAYMENT.DIRECTION, "IN")
                .set(PAYMENT.SOURCE, "MANUAL").set(PAYMENT.STATUS, "ALLOCATED").set(PAYMENT.LEASE_ID, lease)
                .returning(PAYMENT.ID).fetchSingle(PAYMENT.ID);
    }

    private void allocate(long payment, long charge, String amount) {
        owner.insertInto(PAYMENT_ALLOCATION).set(PAYMENT_ALLOCATION.TENANT_ID, tenant)
                .set(PAYMENT_ALLOCATION.PAYMENT_ID, payment).set(PAYMENT_ALLOCATION.CHARGE_ID, charge)
                .set(PAYMENT_ALLOCATION.AMOUNT, new BigDecimal(amount)).execute();
    }

    private MvcTestResult get(TestUser user, String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user)).exchange();
    }

    private MvcTestResult post(TestUser user, String uri, String json) {
        var request = mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, bearer(user));
        if (json != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return request.exchange();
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

    private static String text(MvcTestResult pdf) throws IOException {
        assertThat(pdf).hasStatusOk();
        try (PDDocument document = Loader.loadPDF(pdf.getResponse().getContentAsByteArray())) {
            return new PDFTextStripper().getText(document).replaceAll("[\\s\\u00A0\\u202F]+", " ");
        }
    }
}
